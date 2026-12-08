---
marp: true
theme: default
paginate: true
header: "CPU設計 第6回: CPUのカスタマイズと不要な状態の削除"
footer: "© 2026 Hideaki YANAGISAWA, Dept. of Computer Science and Electronic Engineering, NIT, Tokuyama College"
author: "Hideaki YANAGISAWA"
style: |
  section {
    font-family: 'Helvetica Neue', Arial, 'Hiragino Kaku Gothic ProN', sans-serif;
    font-size: 21px;
    padding: 30px 38px;
  }
  h1 { color: #1e3a8a; font-size: 33px; }
  h2 { color: #1e40af; border-bottom: 2px solid #3b82f6; font-size: 25px; }
  pre { font-size: 15px; margin: 8px 0; }
  .box { background: #eff6ff; border-left: 5px solid #3b82f6; padding: 8px 14px; margin: 8px 0; }
  .warn { background: #fef2f2; border-left: 5px solid #ef4444; padding: 8px 14px; margin: 8px 0; }
  .badge { background: #dbeafe; color: #1e40af; padding: 2px 6px; border-radius: 4px; font-weight: bold; font-size: 16px; }
  table { font-size: 17px; border-collapse: collapse; width: 100%; }
  th, td { border: 1px solid #cbd5e1; padding: 5px 8px; }
  th { background: #f1f5f9; }
---

# CPU設計 第6回: CPUのカスタマイズと不要な状態の削除
### 〜MAR/MDRステートマシンの最適化・CPI削減と性能トレードオフの評価〜

<br>

- **資料作成者**: Hideaki YANAGISAWA
- **講義時間**: 60分 / **演習時間**: 90分
- **対象**: CPU設計 第5回 修了者
- **本日のアジェンダ**:
  1. CPU性能の鉄則（命令数 × CPI × クロック周期）
  2. 現行CPU（11状態 MAR/MDR + ライトバック構成）の無駄サイクル分析
  3. 最適化アプローチ: `sFetch2Addr` の削除（`MAR ← PC + 1` 先読み）
  4. 最適化アプローチ: 即値スキップと `sOpRead`・`sWriteBack` の完全削除（11状態 → 8状態）
  5. 最適化後のタイミングチャートとデータパス変更点
  6. さらなる発展: `sFetch1Addr` 削除とクリティカルパス・トレードオフ
  7. リグレッションテスト・サイクル数計測と全6回総括

<!-- Note:
いよいよCPU設計プロジェクトの最終回、第6回へようこそ！
第1回〜第4回でMAR/MDR＋ライトバック構成の9命令CPU（11状態）を完成させ、第5回でアセンブラを自作しました。
最終回のテーマは、プロセッサアーキテクトの醍醐味である **「カスタマイズと最適化（不要な状態の削除）」** です。
これまで「分かりやすさ・ステージ分離優先」で丁寧に分けていた状態を見直し、不要な状態を削除してCPUを大幅に高速化します！
-->

---

## 1. プロセッサ性能の基本方程式

コンピュータアーキテクチャにおいて、プログラムの実行時間は以下の3要素の積で決まります。

$$\text{実行時間} = \text{実行命令数} \times \text{CPI (Cycles Per Instruction)} \times \text{クロック周期}$$

- **実行命令数**: プログラムと命令セット（ISA）で決まる。
- **CPI（1命令あたりの平均クロックサイクル数）**: **状態遷移（FSM）の設計**で決まる！
- **クロック周期**: 1サイクル内の最長組合せ遅延（**クリティカルパス**）で決まる。

<div class="box">
<b>本日のミッション</b>: 9命令のソフトウェア互換性を100%保ったまま、<b>不要な状態を削除して CPI を劇的に改善</b>せよ！
</div>

<!-- Note:
命令セットを変えずにCPUを速くする王道が「CPI（1命令あたりのサイクル数）を減らすこと」です。
同時に「状態を減らしすぎるとクリティカルパスが延びる」というトレードオフも評価しながら設計していきます。
-->

---

## 2. 現行CPU（11状態）のサイクル分析: どこに無駄があるか？

第4回までに完成させた11状態CPUの各命令サイクル数を観察してみましょう。

| 命令グループ | 現行の状態遷移パス（11状態） | サイクル数 | 発見できる「不要な状態」 |
| :--- | :--- | :---: | :--- |
| **`LD/ALU`（即値）** | `sFetch1Addr`→`sFetch1`→**`sFetch2Addr`**→`sFetch2`→**`sOpAddr`**→**`sOpRead`**→`sExec`→**`sWriteBack`** | **8** | 4状態も短縮余地あり！ |
| **`LD/ALU`（直接/修飾）** | `sFetch1Addr`→`sFetch1`→**`sFetch2Addr`**→`sFetch2`→`sOpAddr`→**`sOpRead`**→`sExec`→**`sWriteBack`** | **8** | `sFetch2Addr`, `sOpRead`, `sWriteBack`！ |
| **`ST`** | `sFetch1Addr`→`sFetch1`→**`sFetch2Addr`**→`sFetch2`→`sStorePrep`→`sStore` | **6** | `sFetch2Addr` が削減可！ |
| **`JMP / JZ`** | `sFetch1Addr`→`sFetch1`→**`sFetch2Addr`**→`sFetch2`→`sBranch` | **5** | `sFetch2Addr` が削減可！ |

- **無駄の正体 1 (`sFetch2Addr`)**: `sFetch1` で `PC + 1` を計算しているのに、`MAR` に入れるためだけに別サイクルを消費！
- **無駄の正体 2 (即値モードの `sOpAddr`/`sOpRead`)**: すでに `MDR` に即値があるのにメモリ読出経路を空回り！
- **無駄の正体 3 (`sOpRead`)**: 非同期読み出し (`Mem`) なら、`sOpAddr` の次の `sExec` で `Mem[MAR]` が即座に確定！
- **無駄の正体 4 (`sWriteBack`)**: 8ビット小規模ALUなら `aluOutReg` を経由せず、`sExec` で直接 `regs(rd)` へ書き戻せる！

<!-- Note:
丁寧に分解して作った11状態CPUだからこそ、こうして並べたときに「どこに無駄があるか」が一目瞭然に見えてきます！
これら4つの無駄を順に削ぎ落としていきましょう。
-->

---

## 3. 最適化アプローチ: `sFetch2Addr` の削除と `PC` 更新の統一

### 1. `sFetch2Addr` の削除（全命令 -1 サイクル）
- `sFetch1` では `PC ← PC + 1` を実行している。
- 同じクロックエッジで **`MAR ← PC + 1`** も同時に設定してしまえば、次のサイクルでそのまま **`sFetch2`** へ直行できる！
- **`sFetch2Addr` 状態をFSMから完全に削除！**

### 2. `sFetch2` での `pcP1` 統一
- 今回の9命令はすべて2バイト固定長命令である。
- したがって **`sFetch2` で常に `pcP1 := true.B`**（`PC ← PC + 1`）とすれば、第2バイト分の `PC` 更新がFetch段階で完了する！
- これにより、`sOpAddr`, `sStore`, 分岐不成立時の `sBranch` から `pcP1` 制御をすべて削除できる！

<!-- Note:
`sFetch1` で `pc + 1.U` を `pc` と `mar` の両方へ同時に書き込むだけで、全命令から `sFetch2Addr` が消えて1サイクル短縮されます。
さらに `sFetch2` で `pcP1 := true.B` に統一すれば、後段の各命令実行状態から `PC + 1` の煩雑な制御がごっそり消え、即値モードのバイパスも非常にシンプルになります。
-->

---

## 4. 最適化アプローチ: 即値スキップと `sOpRead`・`sWriteBack` の完全削除（11 → 8状態）

### 1. 即値モード (`Rx = 11`) での `sOpAddr` スキップ
- `sFetch2` で `LD/ALU` かつ `isImm === true.B` なら、`MDR` にすでに即値が入っているため **`sOpAddr` を飛ばして直接 `sExec` へ遷移！**

### 2. 非同期読み出し (`Mem`) を活かした `sOpRead` の削除
- 非即値の `LD/ALU` でも、`sOpAddr` で `MAR ← EA` を設定した次の `sExec` で `mem.io.rdata` が即座に確定しているため、**`alu.io.inB := Mux(isImm, mdr, mem.io.rdata)`** として **`sOpRead` を削除**！

### 3. `aluOutReg` バイパスによる `sWriteBack` の削除
- 8ビット幅の軽量ALUであれば、`sExec` のエッジで `aluOutReg` を経由せず **`regs(rd) := alu.io.out` を直接書き戻す** ことで **`sWriteBack` も完全削除** できる！

<!-- Note:
これで `sFetch2Addr`、`sOpRead`、`sWriteBack` の3状態が一気にFSMから消滅し、11状態 → 8状態になります！
しかも `MAR` によるアドレス指定（`mem.io.addr := mar`）と、`ST` での `MDR` 書き込み（`mem.io.wdata := mdr`）もそのまま維持されています。
-->

---

## 5. 最適化前後の状態遷移図の比較（11状態 → 8状態）

<p align="center"><img src="figures/cpu_lecture06_fsm_compare.svg" width="780"></p>

<!-- Note:
ビフォー・アフターの比較図です。
`sFetch2Addr`、`sOpRead`、`sWriteBack` の3状態が消滅し、即値命令は `sOpAddr` まで飛び越えるショートカット経路ができています。
-->

---

## 6. データパス変更点の確認

`sFetch2Addr`・`sOpRead`・`sWriteBack` を削除するためにデータパスへ加える変更は、以下の **3点のみ** です。

### 1. `MAR` 入力MUXの3入力化（`pc`, `pc + 1.U`, `ea`）
```text
  pc        ---+
  pc + 1.U  ---+--> [MUX: marSel (2bit)] --> [MAR] (marEn) --> mem.io.addr
  ea        ---+
```

### 2. `Alu.inB` のバイパスMUX追加 と 3. `aluOutReg` の削除（直接書戻し）
```text
  mdr (即値: isImm=1) --------+
                              +--> [MUX: isImm] --> Alu --> regs(rd) (grEn: sExecで直接書戻し!)
  mem.io.rdata (非即値: 0) ---+
```

<!-- Note:
データパスの変更点です。`aluOutReg` を取り除いて `alu.io.out` を直接 `regs(rd)` へ繋ぐことで、回路規模（FF数）を減らしつつ同時に1サイクル短縮できます。
-->

---

## 7. 最適化後のタイミングチャート（`ADD G0, 0x20` の例）

非即値 `ADD G0, 0x20` が **8サイクル → 5サイクル** に短縮される様子を確認しましょう。

```text
Cycle  :      0            1            2            3            4            5
State  : [sFetch1Addr] [ sFetch1  ] [ sFetch2  ] [ sOpAddr  ] [  sExec   ] [sFetch1Addr]
PC     :     0x00         0x00         0x01         0x02         0x02         0x02
MAR    :     ----         0x00         0x01         0x01       EA(0x20)     EA(0x20)
Din    :     ----         0x30         0x20         0x20       Mem[0x20]      ----
IR     :     ----         ----         0x30         0x30         0x30         0x30
MDR    :     ----         ----         ----         0x20         0x20         0x20
Alu.inB:     ----         ----         ----         ----       Mem[0x20]      ----
Regs/Flg:    ----         ----         ----         ----      (エッジ更新)    確定！
```

- **注目**: Cycle 1 (`sFetch1`) で `MAR ← 0x01` を先読みしたため Cycle 2 で即 `sFetch2` に入れ、さらに Cycle 4 (`sExec`) で `Mem[0x20]` が直接 `Alu` を通って書き戻されている！

<!-- Note:
タイミングチャートで最適化の効果を確認しましょう。
もし同じ命令が即値モード（`ADD G0, #0x20`）なら Cycle 3 (`sOpAddr`) すらスキップされ、わずか4サイクルで完了します！
-->

---

## 8. さらなる発展: `sFetch1Addr` の削除（8状態 → 7状態）

もう一歩踏み込んで考えてみましょう。`sFetch1Addr`（`MAR ← PC`）も削除できるでしょうか？

### アイデア: 次命令アドレスの `MAR` 先読み
- **リセット時**: `PC = 0x00`, `MAR = 0x00` なので、いきなり `sFetch1` から開始できる！
- **各命令の最終状態から `sFetch1` へ戻るエッジ**:
  - `sExec`: 同時に **`MAR ← PC`**（すでに次命令を指している！）
  - `sStore`: 同時に **`MAR ← PC`**
  - `sBranch`: 同時に **`MAR ← Mux(jmpCnd, ea, pc)`**（分岐成立なら `EA`、不成立なら `PC` を `MAR` へ先読み！）
- **効果**: **`sFetch1Addr` まで完全削除**でき、全命令がさらに **-1 サイクル（3〜4サイクル）** に高速化！

<!-- Note:
これは発展課題のヒントです！
各命令の最終状態で「次にフェッチすべきアドレス」はすでに分かっているため、それを `sFetch1` に戻るエッジで `MAR` に同時ロードしてしまえば、`sFetch1Addr` という状態自体が消滅します。
-->

---

## 9. 性能トレードオフの工学的評価（重要）

最適化の効果を定量的に比較し、トレードオフを評価しましょう（ベンチマーク: 第4回の「1〜5の総和プログラム」）。

| 構成 | 状態数 | `LD/ALU` (即値/直接) | `ST` | `JMP/JZ` | 総和(1〜5) 実行サイクル | 削減率 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **基本版（第4回）** | 11 | 8 / 8 | 6 | 5 | **177 サイクル** | 基準 |
| **基本最適化（本日基本）** | **8** | **4 / 5** | **5** | **4** | **119 サイクル** | **-32.8%** |
| **発展最適化（本日発展）** | **7** | **3 / 4** | **4** | **3** | **93 サイクル** | **-47.5%** |

### デメリット・注意点（トレードオフ）
1. **クリティカルパスの延長**: 最適化後の `sExec` では **`MAR → Mem非同期読出 → MUX → ALU → Regs/Flags`** が1サイクル内に直列接続されるため、動作クロック周波数の上限（$f_{\max}$）が下がる可能性がある。
2. **同期メモリ (`SyncReadMem` / BRAM) への制約**: 1サイクル遅延のあるBRAMへ載せ替える場合は、`sOpRead` のような1サイクル待ち状態が再び必要になる。

<!-- Note:
177サイクルが119サイクル（約33%短縮）、発展までやれば93サイクル（約47.5%短縮）まで縮みます！
第3回で「クリティカルパスを短くするために分けた `sWriteBack`」を、第6回で「8ビット小規模回路なら統合しても遅延に余裕があるから削る」という判断そのものが、アーキテクチャ設計の真髄です。
-->

---

## 10. 実装に必要なChisel文法例: `ChiselEnum` からの状態削除

> 詳細の確認は **`Lab07`**（`ChiselEnum` と `switch`）を参照してください。

```scala
import chisel3._
import chisel3.util._

// sFetch2Addr, sOpRead, sWriteBack を削除した 8状態列挙体
object OptCpuState extends ChiselEnum {
  val sFetch1Addr, sFetch1, sFetch2,
      sOpAddr, sExec, sStorePrep, sStore, sBranch = Value
}

// sFetch2 での即値スキップと直接遷移
switch(state) {
  is(OptCpuState.sFetch2) {
    mdrEn := true.B; mdrSel := false.B; pcP1 := true.B
    switch(op) {
      is(Opcode.LD, Opcode.ADD, Opcode.SUB, Opcode.AND, Opcode.OR, Opcode.XOR) {
        state := Mux(isImm, OptCpuState.sExec, OptCpuState.sOpAddr)
      }
      // ST -> sStorePrep, JMP_JZ -> sBranch
    }
  }
}
```

<!-- Note:
`ChiselEnum` から不要な状態名を削除すれば、古い遷移先が残っていた場合にコンパイラが即座にエラーで教えてくれるため、安全にリファクタリングできます。
-->

---

## 11. 実装に必要なChisel文法例: バイパスMUXとサイクル数計測

> 詳細の確認は **`Lab02`**（`Mux` / `MuxLookup`）および **`Lab08`**（テストベンチ）を参照してください。

```scala
// 1. CPU内部: MAR 3入力選択と Alu.inB バイパスMUX
val marNext = MuxLookup(marSel, pc)(Seq(
  0.U -> pc,
  1.U -> (pc + 1.U),
  2.U -> ea
))
when(marEn) { mar := marNext }

alu.io.inB := Mux(isImm, mdr, mem.io.rdata)

// 2. テストベンチ側: 終了PC (例: 0x10) 到達までの総サイクル数計測
var cycles = 0
while (dut.io.pc.peek().litValue != 0x10 && cycles < 300) {
  dut.clock.step(1)
  cycles += 1
}
println(s"Completed in $cycles cycles!")
```

<!-- Note:
テストベンチ側で `cycles` カウンタを回して、最適化前（177サイクル）から最適化後（119サイクル／発展93サイクル）への短縮を実測値として確認しましょう。
-->

---

## 12. リグレッションテストの徹底

最適化で最も恐ろしいのは、**「速くなったけれど、ある命令だけ壊れていた（デグレード）」**という事態です。

### 最適化後に必ず回すべき検証項目（第5回のアセンブラを活用！）
1. **全9命令の網羅テスト**: `LD, ST, ADD, SUB, AND, OR, XOR, JMP, JZ`
2. **全アドレッシングモード**:
   - 直接アドレス (`Rx=00`) で `sOpAddr` → `sExec` の `mem.io.rdata` 直結が正しく計算されるか？
   - インデックス修飾 (`G1`, `G2`) で `EA = MDR + RegRx` が正しく `MAR` へ入るか？
   - 即値モード (`Rx=11`) で `sOpAddr` をスキップし、`MDR` の即値が正しく `Alu` へ入るか？
3. **フラグ保持テスト**: `SUB` で `Z=1` になった直後に `LD`（即値／直接の両方）を挟んでも `JZ` が成立するか？
4. **総和ベンチマーク**: 1〜5の総和（119サイクルで `15`）、1〜10の総和（`55`）が一致するか？

<!-- Note:
第5回で作ったアセンブラで生成したテストスイートをそのまま流し込み、最適化前と100%同じ計算結果が得られることを証明します。
-->

---

## 13. 配布スケルトンの拡張ポイント

第6回では、第4回までに完成させた自分の `Cpu.scala`（または第6回用ベーススケルトン）をカスタマイズします。

- **TODO 1**: `CpuState` から `sFetch2Addr`, `sOpRead`, `sWriteBack` を削除する（11状態 → 8状態）。
- **TODO 2**: `marSel` を2ビットに拡張し、`sFetch1` で `MAR ← PC + 1` を設定して直接 `sFetch2` へ遷移させる。
- **TODO 3**: `sFetch2` で `pcP1 := true.B` に統一し、`LD/ALU` 命令で `isImm` なら直接 `sExec`、非即値なら `sOpAddr` へ遷移させる。
- **TODO 4**: `Alu` の `inB` 入力を `Mux(isImm, mdr, mem.io.rdata)` へ変更し、`aluOutReg` を削除して `sExec` で `regs(rd) := alu.io.out` を直接書き戻す。
- **TODO 5**: 第5回のアセンブラで生成したベンチマークを実行し、最適化前後の**総サイクル数とCPI削減率**を計測・比較する。

<!-- Note:
手順はこの5ステップです。1つずつ変更するたびにテストを回す「インクリメンタルな最適化」を行うと、万が一バグが出ても原因をすぐ特定できます。
-->

---

## 14. 全6回 CPU設計プロジェクトの総括

6回の講義・演習を通じて、皆さんは以下のすべてを自力で構築しました。

1. **第1回（Fetch & FSM）**: `MAR`/`MDR` 構成によるマルチサイクル制御と2バイト命令フェッチ
2. **第2回（`LD` / `ST`）**: 汎用レジスタ、実効アドレス計算、`MAR`/`MDR` 経由のメモリ読み書き
3. **第3回（`ALU`）**: 9ビット拡張算術・論理演算と `C / S / Z` フラグレジスタ
4. **第4回（`JMP` / `JZ`）**: 条件分岐による制御フローと9命令CPUの完成
5. **第5回（アセンブラ）**: 2パスアセンブラによるシンボル解決と `mem_init.hex` 自動生成
6. **第6回（最適化）**: 不要状態の削除によるCPI大幅削減と性能トレードオフ評価

<div class="box">
<b>コンピュータのブラックボックスを完全に突破しました！</b><br>
論理ゲート・D-FFから始まり、CPUハードウェア、アセンブラ、そして性能最適化まで——現代のあらゆるコンピュータも同じ原理の延長線上にあります。
</div>

<!-- Note:
全6回の総括です。
基礎編（全8回）とCPU設計編（全6回）を通じて、0と1の論理回路から自作アセンブラが動く最適化済みCPUまでを自分の手で作り上げました。この経験は今後のコンピュータ工学の学びにおいて一生の財産になります。
-->

---

## 15. 本日の演習課題（90分）

### 基本問題（必須・目安 45〜50分）
自作CPUから**不要な状態（`sFetch2Addr`, `sOpRead`, `sWriteBack`）を削除**し、性能向上と機能等価性を実証せよ。
1. `CpuState` を11状態から8状態へ再設計し、`sFetch1` での `MAR ← PC + 1` 先読み、`sFetch2` での `pcP1` 統一・即値スキップ、`Alu.inB` バイパスMUX、`sExec` での直接書戻しを実装する。
2. 第5回の自作アセンブラを用いて「全9命令テスト」および「1〜5の総和プログラム」をアセンブルし、リグレッションテストをすべてパスさせる。
3. 「1〜5の総和プログラム」の実行サイクル数を計測し、最適化前（177サイクル）から最適化後（119サイクル）への短縮を確認・報告する。

### 発展問題（必須・目安 30〜35分）
以下のいずれか（または両方）に挑戦せよ：
- **A. `sFetch1Addr` の完全削除（7状態化）**: リセット時 `MAR=0` と各命令最終状態での次命令 `MAR` 先読みを実装し、総和プログラムの実行サイクル数を **93サイクル** まで短縮せよ。
- **B. 独自命令のカスタマイズ追加**: 未使用の `OP`（例: `0x5: CMP`、`0x9: シフト`、`0xA Rd=10: JC`、または `0xB Rd=01: JNZ`）を1つ以上、CPUとアセンブラの両方に追加し、自作プログラムで動作とサイクル数削減効果を検証せよ。

<!-- Note:
それでは最終回の演習を開始しましょう！基本問題で177サイクル→119サイクルの短縮を達成したら、発展問題で93サイクルや独自命令拡張にも挑戦してください！
-->
