---
marp: true
theme: default
paginate: true
header: "CPU設計 第3回: ALUの実装"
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

# CPU設計 第3回: ALUの実装
### 〜算術・論理演算ユニットの階層化設計とフラグレジスタ制御〜

<br>

- **資料作成者**: Hideaki YANAGISAWA
- **講義時間**: 60分 / **演習時間**: 90分
- **対象**: CPU設計 第2回 修了者
- **本日のアジェンダ**:
  1. 前回（第2回: `LD`/`ST` 命令と `MAR`/`MDR`）の復習
  2. 算術・論理演算5命令（`ADD, SUB, AND, OR, XOR`）の仕様
  3. 9ビット拡張演算とフラグ生成（Carry / Sign / Zero）
  4. フラグレジスタの更新条件（`LD` との重要な違い）
  5. サブモジュール階層化（`Alu`）と **`sExec` → `sWriteBack`（ライトバック）の2段階分離**
  6. 実装に必要なChisel文法例と配布スケルトンの確認

<!-- Note:
CPU設計の第3回へようこそ。
前回までに `MAR` と `MDR` を経由した `LD` / `ST` 命令が動くようになりました。
今回は、CPUの計算中枢である **ALU（Arithmetic Logic Unit）** をサブモジュールとして実装し、`ADD, SUB, AND, OR, XOR` の5命令と、フラグレジスタ（`C, S, Z`）を追加します。
-->

---

## 1. 前回の復習と本日のゴール

### 第2回で完成させたもの
- 汎用レジスタ4本 (`G0, G1, G2, SP`) と実効アドレス計算 (`EA = MDR + RegRx`)
- `LD` 命令 (`sOpAddr` → `sOpRead` → `sExec` → `sWriteBack`) と `ST` 命令 (`sStorePrep` → `sStore`)

### 第3回（本日）のゴール
1. 独立した **`Alu` サブモジュール** を設計し、第6回 (`Lab06`) の知識を活かして階層化する。
2. **`ADD, SUB, AND, OR, XOR`** の5命令を実装し、**`sExec` で演算結果を `aluOutReg` に保存 → 次の `sWriteBack` で汎用レジスタへ書き戻す** 2ステージ構成を完成させる。
3. **フラグレジスタ (`C, S, Z`)** を実装し、演算命令でのみ更新・`LD` 命令では不変となる制御を完成させる。

<!-- Note:
`ADD`〜`XOR` の5命令は、オペランドを `MDR` に読み出すまで（`sFetch1Addr` → `sFetch1` → `sFetch2Addr` → `sFetch2` → `sOpAddr` → `sOpRead`）の流れが第2回の `LD` と完全に同じです。
`sExec` で `aluOutReg` に取り込む値を `mdr` から `alu.io.out` へ差し替え、次の `sWriteBack` で汎用レジスタへ書き戻すだけで、一気に5命令が動作するようになります。
-->

---

## 2. 算術・論理演算5命令の仕様

| 命令 | `OP` (`IR[7:4]`) | 演算内容 | フラグ更新 (`C, S, Z`) |
| :--- | :---: | :--- | :---: |
| **`ADD`** | `0011` (`0x3`) | `Reg[Rd] ← Reg[Rd] + operand` | ◎ 更新 |
| **`SUB`** | `0100` (`0x4`) | `Reg[Rd] ← Reg[Rd] - operand` | ◎ 更新 |
| **`AND`** | `0110` (`0x6`) | `Reg[Rd] ← Reg[Rd] & operand` | ◎ 更新 |
| **`OR`** | `0111` (`0x7`) | `Reg[Rd] ← Reg[Rd] \| operand` | ◎ 更新 |
| **`XOR`** | `1000` (`0x8`) | `Reg[Rd] ← Reg[Rd] ^ operand` | ◎ 更新 |
| *（参考）`LD`* | *`0001` (`0x1`)* | *`Reg[Rd] ← operand`（スルー出力）* | **× 更新しない** |

- **オペランドの決定**:
  - `Rx = 00 / 01 / 10`: `sOpRead` で `MDR ← Mem[MAR]` が完了しているため、`sExec` 時点の `MDR` がオペランド。
  - `Rx = 11`（即値）: `sFetch2` で `MDR ← imm` が入っており `sOpRead` で上書きされないため、やはり `MDR` がオペランド！
- **結論**: どのアドレッシングモードでも、ALUの2入力は常に **`regRd`** と **`mdr`** で統一できる！

<!-- Note:
`MDR` にオペランドが必ず揃う構成になっているため、ALUの入力は常に `regRd` と `mdr` の2本で完結します。
さらに `LD` 命令のときもALUが `mdr` をそのままスルー出力するようにしておけば、汎用レジスタへの書き戻し経路が1本に集約できます。
-->

---

## 3. 9ビット拡張演算とキャリー／ボロー生成

8ビット同士の加算・減算では、**最上位ビット（bit 7）からの桁上がり（Carry）／桁借り（Borrow）** を検出する必要があります。

### 幅拡張演算子（`+&` / `-&`）による9ビット計算（第6回 `Lab06` の復習）
Chisel の幅拡張加算 **`+&`** と幅拡張減算 **`-&`** を使うと、8ビット入力 `inA` (`regRd`), `inB` (`mdr`) の演算結果が自動的に **9ビット幅 (`UInt(9.W)`)** になります。

```text
  ADD : res9 = inA +& inB   -->  res9(8) = Carry (桁上がり),  res9(7, 0) = 8bit結果
  SUB : res9 = inA -& inB   -->  res9(8) = Borrow (桁借り),   res9(7, 0) = 8bit結果
  AND : res9 = inA &  inB   -->  res9(8) = 0 (自動0拡張),     res9(7, 0) = 論理積
  OR  : res9 = inA |  inB   -->  res9(8) = 0 (自動0拡張),     res9(7, 0) = 論理和
  XOR : res9 = inA ^  inB   -->  res9(8) = 0 (自動0拡張),     res9(7, 0) = 排他的論理和
  LD  : res9 = inB          -->  res9(8) = 0 (自動0拡張),     res9(7, 0) = MDR (スルー)
```

- **ポイント**: 8ビットの論理演算結果や `inB` を `UInt(9.W)` のワイヤ `res9` へ代入すると、Chisel が自動的に上位1ビット（bit 8）を `0` で拡張するため、論理演算時は自動的に `C = 0`（キャリークリア）となる！

<!-- Note:
第6回（`Lab06/assignment1/ArithmeticUnit.scala`）で学んだ `+&` と `-&` をそのまま活用します。
通常の `+` / `-` は入力と同じ8ビット幅に丸められてキャリー・ボローが消えてしまいますが、`+&` / `-&` を使えば1ビット広い9ビット結果が得られ、`res9(8)` からそのまま Carry / Borrow を取り出せます。
-->

---

## 4. フラグレジスタ（`C, S, Z`）の定義

ALUの9ビット出力 `res9` から、以下の3つの1ビットフラグを組合せ論理で生成します。

| フラグ | 名称 | 定義（`res9` からの抽出） | 意味・用途 |
| :---: | :--- | :--- | :--- |
| **`C`** | **Carry** | `res9(8)` | 符号なし加算の桁上がり／減算の桁借り |
| **`S`** | **Sign** | `res9(7)` | 8ビット結果の最上位ビット（2の補数表現の符号: `1` なら負） |
| **`Z`** | **Zero** | `res9(7, 0) === 0.U` | 8ビット結果がすべて `0` (`0x00`) のとき `true.B` |

### フラグレジスタの保持と更新
- ALUが生成した `c`, `s`, `z` は、**フラグレジスタ (`flgC`, `flgS`, `flgZ`: 各 `RegInit(false.B)`)** にクロック同期で保存する。
- **更新タイミング**: `sExec` 状態において、**`flgEn === true.B`** のときのみ更新！
  - `OP = ADD, SUB, AND, OR, XOR` → `flgEn = true.B`（更新する）
  - `OP = LD` (`0x1`) → **`flgEn = false.B`（直前の演算フラグを保持する！）**

<!-- Note:
TeC7の仕様でも、`sExec` 状態かつ `OP ≠ LD` のときのみフラグを更新すると明確に定められています。
これにより、`SUB` 等でセットされた `Z` フラグを壊さずに `LD` を挟んでから次の `JZ` で分岐判定を行うことができます。
-->

---

## 5. ALU統合後のデータパス全体像（`aluOutReg` とライトバック分離）

`Alu` の演算結果をいったん **`aluOutReg`（8ビットレジスタ）** に保存し、次の **`sWriteBack`** ステートで汎用レジスタへ書き戻します。

```text
  regs(rd) --(regRd: 8bit)---> +-----------+ --(out: 8bit)--> [aluOutReg] (aluOutEn)
                               |    Alu    |                      |
  MDR -------(mdr: 8bit)-----> | (組合せ)  |                      +--> regs(rd) (grEn: sWriteBack)
                               |           |
  IR[7:4] ---(op: 4bit)------> +-----------+ --(c, s, z)----> [Flag Regs] (flgEn: sExec)
```

### 演算 (`sExec`) とライトバック (`sWriteBack`) を分ける工学的意義
1. **クリティカルパスの分離**: ALUの組合せ演算遅延と、汎用レジスタへの書き込みパスを別サイクルに分離できる。
2. **デバッグの容易さ**: `sExec` 終了時点で `aluOutReg` とフラグを観測し、次の `sWriteBack` でレジスタ反映を確認できる。
3. **単体テストと階層化**: `Alu` は純粋な組合せ回路サブモジュールとして独立させ、境界値テストを容易にする。

<!-- Note:
ここが第3回の重要なアーキテクチャポイントです。
`sExec` では `Alu` の計算結果 `alu.io.out` を `aluOutReg`（演算結果保持レジスタ）へ保存し、同時にフラグ（`C, S, Z`）を更新します。
そして次の `sWriteBack` ステートで、`aluOutReg` の値を汎用レジスタ `regs(rd)` に書き戻します。
このように「EX（実行）」と「WB（ライトバック）」をレジスタで区切る構成は、RISCパイプラインプロセッサの基本構造そのものです。
-->

---

## 6. 演算命令のサイクル別動作（例: `ADD G0, #0x05`）

初期状態 `G0 = 0x03` として、`ADD G0, #0x05`（`OP=0x3, Rd=00, Rx=11`, 第2バイト `0x05`）を追ってみましょう。

1. **`sFetch1Addr` → `sFetch1`**: `MAR ← PC` → `IR ← 0x33`, `PC ← PC + 1`
2. **`sFetch2Addr` → `sFetch2`**: `MAR ← PC` → `MDR ← 0x05`, `OP == 0x3` なので `sOpAddr` へ
3. **`sOpAddr`**: `pcP1 = 1` → `sOpRead`
4. **`sOpRead`**: `isImm == true` なので `mdrEn = 0`（`0x05` を維持） → `sExec`
5. **`sExec`**（演算実行・結果保存・フラグ更新）:
   - `Alu` に `op = 0x3`, `inA = G0 (0x03)`, `inB = MDR (0x05)` が入力 → `out = 0x08, c=0, s=0, z=0`
   - **`aluOutEn = 1`** により **`aluOutReg ← 0x08`**、**`flgEn = 1`** により `(C, S, Z) ← (0, 0, 0)` → `sWriteBack`
6. **`sWriteBack`**（ライトバック: 汎用レジスタ書戻し）:
   - **`grEn = 1`** により **`G0 ← aluOutReg (0x08)`** → `sFetch1Addr`（計 **8サイクル**）

<!-- Note:
`ADD G0, #0x05` の8サイクル動作です。
`sExec` で演算結果をいったん `aluOutReg` に保存し、次の `sWriteBack` で `G0` へ書き戻します。
-->

---

## 7. 第3回時点の制御信号まとめ

第2回の制御表に **`flgEn`** と、デコード対象（`ADD, SUB, AND, OR, XOR` → `sOpAddr`）を追加します。

| 状態 | `marEn` | `marSel` | `irEn` | `mdrEn` | `mdrSel` | `pcP1` | `aluOutEn` | `grEn` | `flgEn` | `memWen` | 次状態 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **`sFetch1Addr`** | `run` | `0` | | | | | | | | | `run ? sFetch1 : 待機` |
| **`sFetch1`** | | | `1` | | | `1` | | | | | `sFetch2Addr` |
| **`sFetch2Addr`** | `1` | `0` | | | | | | | | | `sFetch2` |
| **`sFetch2`** | | | | `1` | `0` | | | | | | `LD/ALU`→`sOpAddr`<br>`ST`→`sStorePrep`<br>`JMP/JZ`→`sBranch` |
| **`sOpAddr`** | `1` | `1` | | | | `1` | | | | | `sOpRead` |
| **`sOpRead`** | | | | `!isImm` | `0` | | | | | | `sExec` |
| **`sExec`** | | | | | | | `1` | | `op =/= 1.U` | | `sWriteBack` |
| **`sWriteBack`** | | | | | | | | `1` | | | `sFetch1Addr` |
| **`sStorePrep`** | `1` | `1` | | `1` | `1` | | | | | | `sStore` |
| **`sStore`** | | | | | | `1` | | | | `1` | `sFetch1Addr` |

<!-- Note:
`sExec` に `flgEn := (op =/= 1.U)` を追加し、`sFetch2` で演算5命令を `sOpAddr` へ振り分けるだけで、制御部が完成します。
-->

---

## 8. 実装に必要なChisel文法例: 幅拡張演算 (`+&` / `-&`) とフラグ抽出

> 詳細の確認は **`Lab06/assignment1/ArithmeticUnit.scala`** を参照してください。

```scala
import chisel3._

// 1. 幅拡張演算子 (+& / -&) による 9ビット算術演算
val addRes = io.inA +& io.inB        // UInt(9.W): bit 8 が Carry
val subRes = io.inA -& io.inB        // UInt(9.W): bit 8 が Borrow

// 2. 8ビット論理演算（UInt(9.W) ワイヤへ代入すると上位ビットは自動で 0 拡張）
val andRes = io.inA & io.inB         // UInt(8.W)
val orRes  = io.inA | io.inB         // UInt(8.W)
val xorRes = io.inA ^ io.inB         // UInt(8.W)

// 3. 9ビット結果 (res9) からの8ビット値とフラグ抽出
val result8 = res9(7, 0)             // 下位8ビット (UInt(8.W))
val carry   = res9(8)                // 最上位1ビット (Bool)
val sign    = result8(7)             // 8ビットのMSB (Bool)
val zero    = (result8 === 0.U(8.W)) // 全ビット0なら true.B (Bool)
```

<!-- Note:
第6回の `ArithmeticUnit` と同じ `+&` / `-&` を使った文法例です。1ビット抽出 `res9(8)` や `result8(7)` は Chisel では `Bool` 型になるため、そのまま出力ポートに接続できます。
-->

---

## 9. 実装に必要なChisel文法例: `switch/is` による演算デコード

> 詳細の確認は **`Lab02`** および **`Lab06/assignment2/LogicUnit.scala`** を参照してください。

```scala
import chisel3._
import chisel3.util._

// 演算結果を格納する 9ビットワイヤを WireDefault で初期化（ラッチ防止）
val res9 = WireDefault(0.U(9.W))
res9 := io.inB                       // デフォルトは inB スルー（LD 等に対応）

switch(io.op) {
  is("h3".U(4.W)) { res9 := io.inA +& io.inB }
  is("h4".U(4.W)) { res9 := io.inA -& io.inB }
  is("h6".U(4.W)) { res9 := io.inA &  io.inB }
  // OR ("h7"), XOR ("h8") も同様に列挙
}
```

<div class="box">
<b>設計のコツ</b>: オペコード定数を <code>object Opcode { val LD = "h1".U(4.W); ... }</code> のように独立した Scala <code>object</code> にまとめておくと、<code>Alu</code> と <code>Cpu</code> の両方から共通参照でき、マジックナンバーによるバグを防げます。
</div>

<!-- Note:
`res9 := io.inB` をデフォルト代入にしておけば、`OP` が `LD` (`0x1`) や未定義コードのときも自動的に `io.inB`（`MDR` の値）が上位0拡張でスルー出力され、透過ラッチも発生しません。
-->

---

## 10. 実装に必要なChisel文法例: サブモジュール接続と複数条件の `is`

> 詳細の確認は **`Lab05`**（階層化設計）および **`Lab06`** を参照してください。

```scala
// 1. サブモジュール（Alu）のインスタンス化とポート接続
val alu = Module(new Alu)
alu.io.op  := op
alu.io.inA := regRd
alu.io.inB := mdr

// 2. sExec: 演算結果を aluOutReg へ保存 ＆ フラグ更新
val aluOutReg = RegInit(0.U(8.W))
when(aluOutEn) { aluOutReg := alu.io.out }
when(flgEn) {
  flgC := alu.io.c
  flgS := alu.io.s
  flgZ := alu.io.z
}

// 3. sWriteBack: 保存した結果を汎用レジスタへ書き戻し
when(grEn) { regs(rd) := aluOutReg }
```

<!-- Note:
`Alu` のインスタンス化と接続、フラグレジスタの同期更新、複数条件 `is(...)` の書き方です。
-->

---

## 11. 境界値ケースの確認（デバッグの要所）

ALUとフラグは、**通常の値だけでなく境界値**で正しく動くことを必ず確認しましょう。

| 演算例 (`inA`, `inB`) | 8bit結果 (`out`) | `C` | `S` | `Z` | 検証意図 |
| :--- | :---: | :---: | :---: | :---: | :--- |
| `ADD`: `0xFF + 0x01` | `0x00` | `1` | `0` | `1` | 8ビット桁あふれ＋結果ゼロ同時発生 |
| `ADD`: `0x7F + 0x01` | `0x80` | `0` | `1` | `0` | 符号ビット(`S`)が `1` に変化 |
| `SUB`: `0x05 - 0x05` | `0x00` | `0` | `0` | `1` | 同値減算によるゼロ検出（`JZ` で頻出！） |
| `SUB`: `0x00 - 0x01` | `0xFF` | `1` | `1` | `0` | アンダーフロー（ボロー発生＋負数） |
| `AND`: `0xF0 & 0x0F` | `0x00` | `0` | `0` | `1` | 論理演算でのゼロ検出と `C=0` |
| `XOR`: `0xAA ^ 0xAA` | `0x00` | `0` | `0` | `1` | 自己XORによるゼロクリア |

<!-- Note:
`Alu` の単体テストで必ず確認すべき境界値ケースです。特に `SUB` によるゼロ検出は次回の `JZ` に直結します。
-->

---

## 12. 配布スケルトンの拡張ポイント

第3回では、スケルトン内の以下の2ファイル（TODO箇所）を実装します。

1. **`Alu.scala`（新規実装）**:
   - ポート: `op: Input(UInt(4.W))`, `inA/inB: Input(UInt(8.W))`, `out: Output(UInt(8.W))`, `c/s/z: Output(Bool())`
   - **TODO 1**: 9ビット拡張による `ADD, SUB, AND, OR, XOR`（およびデフォルト `inB` スルー）の実装
   - **TODO 2**: `out`, `c`, `s`, `z` の出力生成
2. **`Cpu.scala`（第2回からの拡張）**:
   - **TODO 3**: `Alu` のインスタンス化と接続、`sExec` で `aluOutReg := alu.io.out` を保存し `sWriteBack` で `regs(rd) := aluOutReg` を書き戻す
   - **TODO 4**: フラグレジスタ `flgC`, `flgS`, `flgZ` の宣言と `flgEn` 制御（`LD` では更新しない）
   - **TODO 5**: `sFetch2` デコーダに `ADD, SUB, AND, OR, XOR` を追加

<!-- Note:
まずは `Alu` 単体テストをパスさせてから `Cpu.scala` へ統合する「ボトムアップ検証」を徹底しましょう。
-->

---

## 13. よくあるバグとトラブルシューティング

| 症状 | 考えられる原因 | チェック箇所 |
| :--- | :--- | :--- |
| `ADD` の `C` フラグが常に `0` | 通常の `+` で8ビットのまま加算している | 幅拡張演算子 `+&` / `-&` を使ったか？ |
| `LD` を実行すると `Z` フラグが変わる | `sExec` で無条件に `flgEn := true.B` | `flgEn := (op =/= Opcode.LD)` になっているか？ |
| `ADD G0, #5` が動かない | `sFetch2` のデコーダに `ADD` を追加し忘れ | 5命令すべての `OP` を `sOpAddr` へ遷移させたか？ |
| `SUB` の結果が逆（`MDR - RegRd`） | `Alu` の `inA` と `inB` を逆に接続 | `inA := regRd`, `inB := mdr` の順序を確認！ |

<!-- Note:
`SUB` の減算順序ミス（`inA` と `inB` の逆接続）はよく起きるバグなので要注意です。
-->

---

## 14. 第3回のまとめと設計チェックリスト

### 本日のまとめ
1. 独立した組合せ回路サブモジュール **`Alu`** を設計し、9ビット拡張演算で `ADD, SUB, AND, OR, XOR` と `LD` スルー出力を実現した。
2. 演算結果を **`aluOutReg`** へ保存する **`sExec`** と、汎用レジスタへ書き戻す **`sWriteBack`** の2ステージ分離を構築した。
3. **`C` (Carry), `S` (Sign), `Z` (Zero)** の3フラグを生成し、`sExec` で演算命令実行時のみフラグレジスタを更新する制御を実現した。

### 演習前のセルフチェック
- [ ] 幅拡張演算子 (`+&` / `-&`) によるキャリー・ボロー生成の仕組みを理解したか？
- [ ] `LD` 命令で `flgEn` を `false.B` にすべき理由を説明できるか？
- [ ] `Alu` 単体テスト → `Cpu` 統合テストの順で検証する計画を立てたか？

<!-- Note:
ここまでで9命令のうち7命令が動くようになりました。残るは次回の分岐命令（`JMP`, `JZ`）の2つだけです。
-->

---

## 15. 本日の演習課題（90分）

### 基本問題（必須・目安 45〜50分）
配布スケルトンに **`Alu` モジュールとフラグレジスタ** を実装し、5つの演算命令を動作させよ。
1. `Alu.scala` に `ADD, SUB, AND, OR, XOR` および `LD` スルー出力と `C, S, Z` フラグ生成を実装し、単体テスト（境界値を含む）をパスさせる。
2. `Cpu.scala` に `Alu`、`aluOutReg`、フラグレジスタ (`flgC, flgS, flgZ`) を組み込み、`sExec`（演算結果保存＋フラグ更新）→ `sWriteBack`（汎用レジスタ書き戻し）の2ステージ動作を実装する。
3. 統合テストベンチで、5命令それぞれの演算結果およびフラグ変化が期待通りであることを検証する。

### 発展問題（必須・目安 30〜35分）
- メモリ番地 `0x20`〜`0x23` に格納された4つの数値の合計を計算し、その結果の下位4ビットをマスク（`AND`）して `0x30` 番地へ保存する機械語プログラムを作成し、テストベンチで実行結果とフラグ状態を検証せよ。

<!-- Note:
それでは90分の演習を開始します。迷ったときは第6回 `Lab06/assignment1/ArithmeticUnit.scala` や `assignment2/LogicUnit.scala` を参照してください。
-->
