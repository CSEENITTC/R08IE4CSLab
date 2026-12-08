---
marp: true
theme: default
paginate: true
header: "CPU設計 第4回: 分岐命令の実装"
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

# CPU設計 第4回: 分岐命令の実装
### 〜`JMP` / `JZ` による制御フローの実現と9命令CPUの完成〜

<br>

- **資料作成者**: Hideaki YANAGISAWA
- **講義時間**: 60分 / **演習時間**: 90分
- **対象**: CPU設計 第3回 修了者
- **本日のアジェンダ**:
  1. 前回（第3回: ALUとフラグレジスタ）の復習
  2. `JMP` / `JZ` 命令のフォーマットとデコード仕様
  3. 分岐条件の判定論理 (`jmpCnd`) と `sBranch` の詳細動作
  4. `PC` 更新制御の優先順位とデータパス全体図（9命令完成版）
  5. ループプログラム（1〜5の総和）の動作トレースとサイクル数見積もり
  6. 実装に必要なChisel文法例と配布スケルトンの確認

<!-- Note:
CPU設計の第4回へようこそ。
前回までに `LD, ST, ADD, SUB, AND, OR, XOR` の7命令が完成しました。
今回、残る **`JMP`（無条件分岐）** と **`JZ`（ゼロ条件分岐）** を実装することで、条件判断とループを備えた汎用9命令CPUが完成します！
-->

---

## 1. 前回の復習と本日のゴール

### 第3回で完成させたもの
- `Alu` サブモジュール（9ビット拡張演算: `ADD, SUB, AND, OR, XOR`, `LD` スルー）
- フラグレジスタ `flgC`, `flgS`, `flgZ`（`sExec` で `flgEn` により演算命令時のみ更新）

### 第4回（本日）のゴール
1. **`JMP`（無条件分岐）** と **`JZ`（`Z == 1` のとき分岐）** を実装する。
2. `flgZ` を制御部（Control Unit）へフィードバックし、成立時は `PC ← EA`、不成立時は `PC ← PC + 1` と切り替える回路を構築する。
3. **全9命令が揃ったCPU**で、ループを含む実用的なアルゴリズム（総和計算等）を実行・検証する。

<!-- Note:
ハードウェアの追加量自体はコンパクトですが、分岐不成立時の `PC + 1` 忘れなど1バイトずれのバグが起きやすいため、サイクル単位で丁寧に確認しましょう。
-->

---

## 2. `JMP` と `JZ` の命令フォーマット

TeC7の仕様では、`JMP` と `JZ` は**同じオペコード `OP = 1010 (0xA)`** を共有し、**`Rd` フィールド (`IR[3:2]`)** で分岐種別を区別します。

```text
  第1バイト (Fetch1 → IR)                    第2バイト (Fetch2 → MDR)
  +-----------+-------+-------+              +-------------------------------+
  | OP = 1010 |  Rd   |  Rx   |              |      ジャンプ先アドレス         |
  +-----------+-------+-------+              +-------------------------------+
      (0xA)     2 bit   2 bit                            8 bit
```

| 命令 | `OP` (`IR[7:4]`) | `Rd` (`IR[3:2]`) | `Rx` (`IR[1:0]`) | 分岐条件 |
| :--- | :---: | :---: | :---: | :--- |
| **`JMP`** | `1010` (`0xA`) | **`00`** | `00`: 直接 (`EA = MDR`)<br>`01`: `G1` 修飾 (`EA = MDR + G1`)<br>`10`: `G2` 修飾 (`EA = MDR + G2`) | 常に成立 (`true`) |
| **`JZ`** | `1010` (`0xA`) | **`01`** | 同上（※ `11` 即値は使用不可） | **`flgZ === true.B`** |

- **ポイント**: `sFetch2` 終了時点で第2バイトが `MDR` に入っているため、`sBranch` に入った瞬間には `EA = MDR + RegRx` がすでに確定している！

<!-- Note:
分岐命令でも `EA = MDR + RegRx` をそのまま使うため、直接ジャンプだけでなく `G1`/`G2` を用いたインデックス分岐も自動的に動作します。
-->

---

## 3. 分岐条件の判定論理 (`jmpCnd`)

`sBranch` 状態において分岐を実行するか否かを表す1ビット信号 `jmpCnd` は、以下の組合せ論理で表現できます。

$$\text{isJmp} = (\text{rd} == \texttt{00}_2)$$
$$\text{isJz}  = (\text{rd} == \texttt{01}_2)$$
$$\text{jmpCnd} = \text{isJmp} \lor (\text{isJz} \land \text{flgZ})$$

- **分岐成立 (`jmpCnd == 1`)**:
  - `pcJmp = true.B`, `pcP1 = false.B` → 次のクロックエッジで **`PC ← EA`**（分岐先へジャンプ！）
- **分岐不成立 (`jmpCnd == 0`)**:
  - `pcJmp = false.B`, `pcP1 = true.B` → 次のクロックエッジで **`PC ← PC + 1`**（第2バイトを読み飛ばし、直後の命令へ進む！）

<!-- Note:
分岐不成立時の `PC ← PC + 1` を忘れると、第2バイト（飛び先アドレス）を次の命令のOPコードとして誤ってフェッチしてしまいます。`pcJmp := jmpCnd` と `pcP1 := !jmpCnd` の排他設定を必ず守ってください。
-->

---

## 4. `sBranch` のサイクル別動作

アドレス `0x0A` に `JZ 0x0E`（`0xA4, 0x0E`）があり、直後の `0x0C` に次の命令がある場合を考えます。

### ケースA: 分岐成立 (`flgZ == 1`)
1. **`sFetch1Addr` → `sFetch1`**: `MAR ← 0x0A` → `IR ← 0xA4`, `PC ← 0x0B`
2. **`sFetch2Addr` → `sFetch2`**: `MAR ← 0x0B` → `MDR ← 0x0E`, `OP == 0xA` なので `sBranch` へ
3. **`sBranch`**: `jmpCnd = 1` → **`pcJmp = 1`** により `PC ← EA (0x0E)` → `sFetch1Addr`（次は `MAR ← 0x0E` で実行！）

### ケースB: 分岐不成立 (`flgZ == 0`)
1. **`sFetch1Addr` → `sFetch1`**: `MAR ← 0x0A` → `IR ← 0xA4`, `PC ← 0x0B`
2. **`sFetch2Addr` → `sFetch2`**: `MAR ← 0x0B` → `MDR ← 0x0E` → `sBranch`
3. **`sBranch`**: `jmpCnd = 0` → **`pcP1 = 1`** により `PC ← 0x0B + 1 = 0x0C` → `sFetch1Addr`（次は `MAR ← 0x0C` で実行！）

- **共通点**: 成立・不成立にかかわらず、分岐命令は常に **計5サイクル** で完了する。

<!-- Note:
`sBranch` のあと `sFetch1Addr` に戻ることで、更新されたばかりの新しい `PC` が自動的に `MAR` へセットされます。MAR構成の分かりやすさがここでも活きています。
-->

---

## 5. `PC` 更新制御の優先順位と安全性

`PC` レジスタの更新要因は **`pcJmp`** と **`pcP1`** の2種類になります。

```text
  リセット時: PC ← 0x00
  クロック立ち上がりエッジ:
    if (pcJmp)      PC ← EA       (分岐成立)
    else if (pcP1)  PC ← PC + 1   (通常の命令進行・分岐不成立)
    else            PC ← PC       (保持)
```

- **排他性の保証**: `sBranch` では `pcJmp := jmpCnd`, `pcP1 := !jmpCnd` と記述するため同時に `true.B` にはならない。
- **フェイルセーフ**: `when(pcJmp) { ... }.elsewhen(pcP1) { ... }` と優先順位を明示しておくことで意図が明確になる。

<!-- Note:
第3回（基礎編 `Lab03`）で学んだ「ロード優先・インクリメント次点」の定番カウンタ構造そのままです。
-->

---

## 6. 全9命令完成版: 制御信号の完全真理値表

**全11状態・全9命令** の完全な制御表です（空欄は `0` / `false`）。

| 状態 | `marEn` | `marSel` | `irEn` | `mdrEn` | `mdrSel` | `pcP1` | `pcJmp` | `aluOutEn` | `grEn` | `flgEn` | `memWen` | 次状態 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **`sFetch1Addr`** | `run` | `0` | | | | | | | | | | `run ? sFetch1 : 待機` |
| **`sFetch1`** | | | `1` | | | `1` | | | | | | `sFetch2Addr` |
| **`sFetch2Addr`** | `1` | `0` | | | | | | | | | | `sFetch2` |
| **`sFetch2`** | | | | `1` | `0` | | | | | | | `OP` で3分岐 |
| **`sOpAddr`** | `1` | `1` | | | | `1` | | | | | | `sOpRead` |
| **`sOpRead`** | | | | `!isImm` | `0` | | | | | | | `sExec` |
| **`sExec`** | | | | | | | | `1` | | `op=/=1` | | `sWriteBack` |
| **`sWriteBack`** | | | | | | | | | `1` | | | `sFetch1Addr` |
| **`sStorePrep`** | `1` | `1` | | `1` | `1` | | | | | | | `sStore` |
| **`sStore`** | | | | | | `1` | | | | | `1` | `sFetch1Addr` |
| **`sBranch`** | | | | | | `!jmpCnd` | `jmpCnd` | | | | | `sFetch1Addr` |

<!-- Note:
全9命令を動かす完全真理値表です！
MAR / MDR 構成のおかげで、どの状態も役割が1つ（または明確な組）に絞られており、バグの入り込む余地が極めて小さい設計になっています。
-->

---

## 7. 全9命令完成版: CPU全体データパス図

<p align="center"><img src="figures/cpu_lecture04_datapath.svg" width="760"></p>

<!-- Note:
第1回〜第4回で積み上げたCPUの完成図です。
左端の `Flags (C, S, Z)` から最上段の `Control Unit` へ戻る赤い `flgZ` フィードバック線と、`EA 加算器` から `PC` への分岐先ロード線（`pcJmp`）が、計算結果に応じてプログラムの実行経路を自律的に変える心臓部です。
-->

---

## 8. 実装に必要なChisel文法例: 分岐条件の論理式

> 詳細の確認は **`Lab01`**（論理演算）および **`Lab02`** を参照してください。

```scala
import chisel3._

// 1. Rd フィールドによる分岐種別の判定
val isJmp  = (rd === 0.U(2.W))
val isJz   = (rd === 1.U(2.W))

// 2. フラグとの論理積・論理和による分岐成立信号の生成
val jmpCnd = isJmp || (isJz && flgZ)

// 3. sBranch 状態での排他的な PC 制御
switch(state) {
  is(CpuState.sBranch) {
    pcJmp := jmpCnd
    pcP1  := !jmpCnd
    state := CpuState.sFetch1Addr
  }
}
```

<!-- Note:
`sBranch` 内での `pcJmp` と `pcP1` の排他制御の文法例です。
-->

---

## 9. 実装に必要なChisel文法例: 優先順位付き `PC` 更新とデコード拡張

> 詳細の確認は **`Lab03`**（ロード付きカウンタ）および **`Lab07`**（FSM遷移）を参照してください。

```scala
// 1. 分岐優先のプログラムカウンタ更新
when(pcJmp) {
  pc := ea
}.elsewhen(pcP1) {
  pc := pc + 1.U
}

// 2. sFetch2 での分岐命令デコード追加
switch(op) {
  is(Opcode.LD, Opcode.ADD, Opcode.SUB, Opcode.AND, Opcode.OR, Opcode.XOR) {
    state := CpuState.sOpAddr
  }
  is(Opcode.ST) {
    state := CpuState.sStorePrep
  }
  is(Opcode.JMP_JZ) {
    state := CpuState.sBranch
  }
}
```

<!-- Note:
`when(pcJmp) { pc := ea }.elsewhen(pcP1) { pc := pc + 1.U }` で、`PC` の更新優先順位を明確に記述します。
-->

---

## 10. ループプログラムの動作トレース（1から5の総和）

完成した9命令CPUで、**`1 + 2 + 3 + 4 + 5 = 15 (0x0F)`** を計算するプログラムを追ってみましょう！

| 番地 | 機械語 | アセンブリ相当 | 役割 |
| :---: | :---: | :--- | :--- |
| `0x00` | `13 00` | `LD  G0, #0` | `G0` (合計 sum) = 0 |
| `0x02` | `17 05` | `LD  G1, #5` | `G1` (カウンタ n) = 5 |
| `0x04` | `24 20` | `ST  G1, 0x20` | `loop:` `Mem[0x20] ← G1`（`ADD` 用一時保存） |
| `0x06` | `30 20` | `ADD G0, 0x20` | `G0 ← G0 + Mem[0x20]` |
| `0x08` | `47 01` | `SUB G1, #1` | `G1 ← G1 - 1`（`G1 == 0` なら `Z = 1`！） |
| `0x0A` | `A4 0E` | `JZ  0x0E` | `Z == 1` なら `done (0x0E)` へ脱出 |
| `0x0C` | `A0 04` | `JMP 0x04` | そうでなければ `loop (0x04)` へ戻る |
| `0x0E` | `20 21` | `ST  G0, 0x21` | `done:` 結果を `Mem[0x21]` へ保存 |
| `0x10` | `A0 10` | `JMP 0x10` | 無限ループで停止（`HALT` の代替） |

<!-- Note:
9命令だけでカウントダウンループによる総和計算が綺麗に書けます。末尾の `0x10: JMP 0x10` は自己ループによる終了・停止表現です。
-->

---

## 11. プログラム実行時のサイクル数見積もり

先ほどの「1〜5の総和プログラム」を実行するのに必要なクロックサイクル数を計算しましょう（基本11状態版）。

- **各命令のサイクル数**: `LD/ALU` = **8**, `ST` = **6**, `JMP/JZ` = **5**
- **初期化** (`0x00`, `0x02`): `LD` (8) + `LD` (8) = **16 サイクル**
- **ループ本体 1〜4周目** (`JZ` 不成立 → `JMP` 実行):
  - `ST`(6) + `ADD`(8) + `SUB`(8) + `JZ`(5) + `JMP`(5) = **32 サイクル × 4周 = 128 サイクル**
- **ループ本体 5周目** (`G1=0` で `JZ` 成立 → `done` へ):
  - `ST`(6) + `ADD`(8) + `SUB`(8) + `JZ`(5) = **27 サイクル**
- **結果保存** (`0x0E`): `ST` (6) = **6 サイクル**
- **合計**: $16 + 128 + 27 + 6 = \mathbf{177\text{ サイクル}}$ で `Mem[0x21] = 15 (0x0F)` に到達！

<div class="box">
<b>第6回への伏線</b>: この<b>177サイクル</b>を、第6回の「不要な状態の削除」によってどこまで短縮できるか、ぜひ覚えておいてください！
</div>

<!-- Note:
テストベンチでは200サイクル程度クロックを進めれば確実に `0x10: JMP 0x10` に到達します。
この「177サイクル」が、第6回で最適化効果を測るベンチマーク基準値になります。
-->

---

## 12. 配布スケルトンの拡張ポイント

第4回では、第3回の `Cpu.scala` に以下の TODO を追加して **9命令CPUを完成** させます。

1. **分岐判定論理の追加**:
   - `isJmp` (`rd === 0.U`), `isJz` (`rd === 1.U`), `jmpCnd = isJmp || (isJz && flgZ)` を定義。
2. **`sFetch2` デコーダの拡張**:
   - `op === Opcode.JMP_JZ` (`0xA`) のとき `sBranch` へ遷移させる。
3. **`sBranch` 状態の実装**:
   - `pcJmp := jmpCnd`, `pcP1 := !jmpCnd`, 次状態を `sFetch1Addr` に設定。
4. **`PC` 更新ロジックの拡張**:
   - `when(pcJmp) { pc := ea }.elsewhen(pcP1) { pc := pc + 1.U }` を実装。

<!-- Note:
実装箇所はこの4点だけです。これで全9命令のハードウェアが完成します。
-->

---

## 13. よくあるバグとトラブルシューティング

| 症状 | 考えられる原因 | チェック箇所 |
| :--- | :--- | :--- |
| `JZ` 不成立時に暴走する | `sBranch` で不成立時の `pcP1` が立っていない | `pcP1 := !jmpCnd` になっているか？ |
| `JMP` で `PC` が `+1` されてしまう | `PC` 更新で `pcP1` を `pcJmp` より先に書いている | `when(pcJmp)` を先に評価しているか？ |
| `JZ` が常に飛ぶ／常に飛ばない | `Rd` の比較値ミス、または `flgZ` 接続忘れ | `JMP` は `Rd=00`、`JZ` は `Rd=01`！ |
| `SUB` 直後に `LD` を挟んで `JZ` した | 第3回の `flgEn` バグが潜んでいる | `LD` で `flgEn = false.B` か再確認！ |

<!-- Note:
ループが終わらないときは、1サイクルごとに `state`, `pc`, `mar`, `ir`, `mdr`, `flgZ` をログ出力してトレースすると一発で原因が分かります。
-->

---

## 14. 第4回のまとめと設計チェックリスト

### 本日のまとめ
1. `JMP` (`OP=0xA, Rd=00`) と `JZ` (`OP=0xA, Rd=01`) を実装し、**9命令すべてのハードウェア設計が完了**した。
2. `flgZ` を制御部へフィードバックし、`sBranch` で成立時 `PC ← EA`、不成立時 `PC ← PC + 1` と切り替える仕組みを構築した。
3. ループと条件脱出を組み合わせた総和計算プログラムを自作CPU上で実行できるようになった（177サイクル）。

### 演習前のセルフチェック
- [ ] `JMP` と `JZ` がどちらも `OP = 0xA` で、`Rd` ビットで区別されることを理解したか？
- [ ] 分岐不成立時に `PC ← PC + 1` が必要な理由を説明できるか？
- [ ] 全11状態・全9命令の制御真理値表と自分の実装に矛盾がないか？

<!-- Note:
これでハードウェア第一版が完成です！次回（第5回）は、ハンドアセンブルから解放されるために「2パスアセンブラ」を自作します。
-->

---

## 15. 本日の演習課題（90分）

### 基本問題（必須・目安 45〜50分）
配布スケルトンに **`JMP` / `JZ` 命令** を実装し、9命令CPUを完成させよ。
1. `Cpu.scala` に `jmpCnd`、`sBranch` 制御、`PC` のジャンプ更新を追加する。
2. 単体テストで以下3パターンをすべて検証する：
   - `JMP` による無条件ジャンプ
   - `JZ` の分岐成立（`Z == 1` のとき `EA` へジャンプ）
   - `JZ` の分岐不成立（`Z == 0` のとき直後の命令へ進む）
3. 「1から5の総和（結果 `15 = 0x0F`）」を計算する機械語プログラムを実行し、`G0 == 15` かつ `Mem[0x21] == 15` となることを検証する。

### 発展問題（必須・目安 30〜35分）
- 1から10の総和（結果 `55 = 0x37`）、または配列（`0x20`〜`0x24` の5要素）の合計をインデックス修飾 (`G1`)＋ループ (`SUB`, `JZ`, `JMP`) で計算する機械語プログラムを作成し、テストベンチで動作と総サイクル数を検証せよ。

<!-- Note:
それでは90分の演習を開始します！自作CPU上で総和プログラムが動く感動をぜひ味わってください。
-->
