---
marp: true
theme: default
paginate: true
header: "CPU設計 第1回: 状態遷移とFetch"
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

# CPU設計 第1回: 状態遷移とFetch
### 〜TeC7アーキテクチャとMAR/MDR構成による8ビットCPUの命令フェッチ〜

<br>

- **資料作成者**: Hideaki YANAGISAWA
- **講義時間**: 60分 / **演習時間**: 90分
- **対象**: Chisel基礎（第1回〜第8回）修了者
- **本日のアジェンダ**:
  1. 全6回 CPU設計プロジェクトのロードマップ
  2. これまでのChisel知識とCPU構成要素の対応
  3. 設計対象CPU（TeC7準拠 8ビットCPU）のレジスタとMAR/MDR構成
  4. 実装する9命令と命令フォーマット・アドレッシングモード
  5. マルチサイクル制御と状態遷移（FSM）の全体像
  6. Fetchサイクル（`MAR` への `PC` 設定、`IR` / `MDR` への取り込み）
  7. 外部リセットボタン（`resetSw`）による初期化とChisel文法例・スケルトン確認

<!-- Note:
いよいよ今回から全6回にわたり、自分たちの手で8ビットCPUを設計・実装するプロジェクトに入ります。
参考にするのは、徳山高専の教育用コンピュータ「TeC7」の8ビットCPUアーキテクチャです。
メモリとのインタフェースには、コンピュータアーキテクチャの王道である **MAR（メモリアドレスレジスタ）** と **MDR（メモリデータレジスタ）** を明示的に設ける構成を採用します。
なお、本講義資料では完成形のコードは掲載しません。必要な文法例と設計図を示しますので、詳細の確認はこれまでに自分が実装した Lab01〜Lab08 のコードを参照しながら、配布されたスケルトンを完成させていきましょう。
-->

---

## 1. 全6回 CPU設計ロードマップ

6回の講義・演習を通じて、**ハードウェア設計 → ツール作成 → アーキテクチャ最適化**までを一貫して体験します。

| 回 | テーマ | 実装・達成目標 |
| :---: | :--- | :--- |
| **第1回** | **状態遷移とFetch** | CPU骨格、制御FSM、`PC` / `MAR` / `IR` / `MDR` による2バイト命令フェッチ |
| **第2回** | **LoadとStore命令の実装** | 汎用レジスタ群、実効アドレス計算、`MAR`/`MDR` 経由の `LD` / `ST` |
| **第3回** | **ALUの実装** | `ADD`, `SUB`, `AND`, `OR`, `XOR` 演算器とフラグレジスタ (`C, S, Z`) |
| **第4回** | **分岐命令の実装** | `JMP`, `JZ` による制御フロー変更、9命令フル動作・ループ実行 |
| **第5回** | **アセンブラの実装** | 2パスアセンブラの自作と `mem_init.hex` 自動生成・実機/シム連携 |
| **第6回** | **CPUカスタマイズと最適化** | 不要な状態の削除によるサイクル数（CPI）削減と性能評価 |

<!-- Note:
全6回の見取り図です。
第1回から第4回では、MARとMDRを経由する教科書的で分かりやすいステートマシンで9命令すべてを確実に動かします。
第5回でアセンブラを自作し、最終回の第6回では「MARセット専用状態や不要な中継状態」を削り落としてCPUを劇的に高速化するカスタマイズに挑戦します。
-->

---

## 2. これまでのChisel知識との対応表

CPUは**第1回〜第8回で実装した部品の集合体**です。詳細の確認が必要な場合は、該当する過去の実装コードを必ず参照してください。

| CPUの構成要素 | 対応する過去の講義・演習 | 参照すべき実装コード |
| :--- | :--- | :--- |
| **ビット演算・加算** | 第1回: 組合せ回路の基礎 | `Lab01` 全加算器・論理演算 |
| **MUX・デコーダ・ラッチ防止** | 第2回: Muxとデコーダ | `Lab02` `Mux`, `when`, `switch`, `WireDefault` |
| **PC・MAR・IR・MDR** | 第3回: 順序回路とカウンタ | `Lab03` `RegInit`, イネーブル付きカウンタ |
| **モジュール階層化** | 第5回: 構造化設計 | `Lab05` サブモジュール接続 (`Module(new ...)`) |
| **演算器（ALU）** | 第6回: ALUの構造化設計 | `Lab06` `ArithmeticUnit`, `LogicUnit` |
| **制御部（Control Unit）** | 第7回: 有限状態機械 (FSM) | `Lab07` `FourStateFSM` (`ChiselEnum`) |
| **メモリ・汎用レジスタ** | 第8回: メモリと非同期読み出し | `Lab08` `Memory256`, `RegisterFile8x8` |

<!-- Note:
この対応表は常に手元に置いておいてください。
Chiselの細かい書き方やテストベンチの記述方法を忘れた場合は、まず自分が過去に書いた `Lab01`〜`Lab08` のコードを見返す習慣をつけましょう。
-->

---

## 3. 設計対象CPUの全体仕様と MAR / MDR 構成

TeC7の8ビットCPUをベースに、メモリアクセスを **`MAR` / `MDR` 経由で統一** したアーキテクチャを採用します。

- **データ幅・アドレス空間**: ともに **8ビット**（256バイト、`Mem(256, UInt(8.W))`、ノイマン型）
- **メモリインタフェースの鉄則**:
  - メモリのアドレス入力は**常に `MAR` を接続**（`mem.io.addr := mar`）
  - メモリとのデータ読み書き（第2バイト、オペランド読出、ストア書込）は **`MDR` を経由**
- **内部レジスタ構成（すべて8ビット）**:
  - **汎用レジスタ (4本)**: `G0`, `G1`, `G2`, `SP`（`00`〜`11`）
  - **プログラムカウンタ (`PC`)**: 次にフェッチする命令アドレス（リセット時 `0x00`）
  - **メモリアドレスレジスタ (`MAR`)**: メモリへ出力するアドレスを保持
  - **命令レジスタ (`IR`)**: Fetch1 で読み出した第1バイトを保持（`OP[7:4]`, `Rd[3:2]`, `Rx[1:0]`）
  - **メモリデータレジスタ (`MDR`)**: Fetch2 で読み出した第2バイトや、メモリ読み書きデータを保持
  - **フラグレジスタ (各1ビット)**: `C` (Carry), `S` (Sign), `Z` (Zero)

<!-- Note:
本設計の最大の特徴である MAR / MDR 構成です。
メモリへアクセスするときは「まず MAR にアドレスを渡す → 次のサイクルで Mem[MAR] を読み書きする」という明確な2ステップを踏みます。
また、Fetch1 では読み出した第1バイトを `IR` へ、Fetch2 では読み出した第2バイトを `MDR` へ格納します。
`MAR` と `MDR` をレジスタとして明示することで、データパス上のデータの流れとクロック境界が非常に見通し良くなります。
-->

---

## 4. 実装する9命令とオペコード一覧

全6回を通じて実装する命令セットは以下の **9命令** です（TeC7のオペコード体系に準拠）。

| 命令 | 分類 | `OP` (`IR[7:4]`) | `Rd` (`IR[3:2]`) | 動作概要 | 担当回 |
| :--- | :--- | :---: | :---: | :--- | :---: |
| **`LD`** | 転送 | `0001` (`0x1`) | 格納先 (`00`〜`11`) | `Reg[Rd] ← operand`（フラグ不変） | 第2回 |
| **`ST`** | 転送 | `0010` (`0x2`) | 参照元 (`00`〜`11`) | `Mem[EA] ← Reg[Rd]` | 第2回 |
| **`ADD`** | 算術 | `0011` (`0x3`) | 対象/格納先 | `Reg[Rd] ← Reg[Rd] + operand`, フラグ更新 | 第3回 |
| **`SUB`** | 算術 | `0100` (`0x4`) | 対象/格納先 | `Reg[Rd] ← Reg[Rd] - operand`, フラグ更新 | 第3回 |
| **`AND`** | 論理 | `0110` (`0x6`) | 対象/格納先 | `Reg[Rd] ← Reg[Rd] & operand`, フラグ更新 | 第3回 |
| **`OR`** | 論理 | `0111` (`0x7`) | 対象/格納先 | `Reg[Rd] ← Reg[Rd] \| operand`, フラグ更新 | 第3回 |
| **`XOR`** | 論理 | `1000` (`0x8`) | 対象/格納先 | `Reg[Rd] ← Reg[Rd] ^ operand`, フラグ更新 | 第3回 |
| **`JMP`** | 分岐 | `1010` (`0xA`) | `00` | `PC ← EA`（無条件分岐） | 第4回 |
| **`JZ`** | 分岐 | `1010` (`0xA`) | `01` | `if (Z == 1) PC ← EA`（ゼロ分岐） | 第4回 |

<!-- Note:
実装対象の9命令です。
TeC7本家のオペコード割り当てに準拠しているため、番号が一部飛んでいますが（`0x5`, `0x9` 等）、TeC7の命令表やアセンブラ資産とそのまま互換性を保てます。
`JMP` と `JZ` はどちらも `OP = 0xA` であり、`Rd` フィールド（`00` か `01`）で区別されます。
-->

---

## 5. 命令フォーマットとアドレッシングモード

今回扱う9命令はすべて **2バイト固定長命令**（第1バイト＋第2バイト）としてメモリに格納されます。

<p align="center"><img src="figures/cpu_lecture01_inst_format.svg" width="760"></p>

### アドレッシングモード（`Rx = IR[1:0]` の意味）
| `Rx` | モード名 | 実効アドレス `EA` / オペランド | 使用可能命令 |
| :---: | :--- | :--- | :--- |
| `00` | **直接アドレス** | `EA = MDR`（`Mem[MDR]` を参照） | 全9命令 |
| `01` | **インデックス (`G1`)** | `EA = MDR + G1` | 全9命令 |
| `10` | **インデックス (`G2`)** | `EA = MDR + G2` | 全9命令 |
| `11` | **即値 (Immediate)** | `MDR` の値そのものをデータとして使用 | `LD, ADD, SUB, AND, OR, XOR` |

<!-- Note:
命令フォーマットとアドレッシングモードです。
Fetch2 で第2バイトが `MDR` に入るため、実効アドレス `EA` は `MDR + RegRx` として計算され、即値モードでは `MDR` の値そのものが計算のオペランドとして使われます。
-->

---

## 6. CPUの内部構成: MAR / MDR を中心としたデータパス

CPUは **データパス（Datapath）** と **制御部（Control Unit: Decoder + FSM）** に分離して設計します。

<p align="center"><img src="figures/cpu_lecture01_datapath.svg" width="760"></p>

- **アドレス経路**: `PC` や `EA` は必ず `MAR` に格納され、`MAR` の出力がそのままメモリアドレス `addr` となる。
- **データ経路**: Fetch1 の命令語は `IR` へ、それ以外のメモリ読み書きデータはすべて `MDR` を経由する。

<!-- Note:
`MAR` と `MDR` を据えたCPUの全体ブロック図です。
メモリから見ると、アドレスは常に `MAR` から、書き込みデータは常に `MDR` から供給される極めてクリーンな構成になっています。
第1回では、このうち `PC`, `MAR`, `IR`, `MDR` と、制御部（Control Unit）の骨格を構築します。
-->

---

## 7. マルチサイクル実行と状態遷移の全体像

`MAR` は同期レジスタであるため、**「`MAR` にアドレスを渡す状態」** と **「`Mem[MAR]` を読み書きする状態」** を明確に分けて遷移します（全11状態）。

<p align="center"><img src="figures/cpu_lecture01_fsm.svg" width="760"></p>

<!-- Note:
これが MAR / MDR 構成における全11状態の状態遷移図です。
1サイクルに1つの明確な仕事（アドレス設定、読み出し、演算、ライトバック、書き込み）を割り当てているため、同期順序回路として1サイクルのズレも起きない極めて堅牢な設計になっています。
そして、この「あえて丁寧に分けた状態（`sFetch2Addr`, `sOpRead`, `sWriteBack` 等）」を、最終回の第6回で「不要な状態の削除」として最適化・統合していきます！
-->

---

## 8. 第1回の核心: Fetch1（`MAR ← PC` と `IR` への取り込み）

Fetch1 は、**`MAR` へ `PC` を渡すステップ**と、**`Mem[MAR]` を `IR` へ取り込むステップ**の2クロックで確実に実行します。

### 状態 `sFetch1Addr`: Fetch1 アドレス設定（ステップ実行の待機点・`MAR` に `PC` を渡す）
- **ステップ実行**: 1命令の処理が終わるたびに必ず `sFetch1Addr` で停止し、`Run` ボタン入力（`run`）を待つ
- `run == 1`（`Run` ボタン押下）の場合:
  - `marSel = 0` (`PC`), **`marEn = 1`**: クロックエッジで **`MAR ← PC`**
  - 次状態: `sFetch1`（ここから1命令分の処理を開始）
- `run == 0` の場合: `marEn = 0` のまま `sFetch1Addr` で待機

### 状態 `sFetch1`: Fetch1 命令語取り込み（`IR` へ書き込み）
- `MAR` にはすでに命令第1バイトのアドレスが入っており、非同期読み出しにより `Mem[MAR]` が `Din` に確定している
- **`irEn = 1`**: クロックエッジで **`IR ← Din`**（`OP = Din(7,4)`, `Rd = Din(3,2)`, `Rx = Din(1,0)`）
- **`pcP1 = 1`**: 同時に **`PC ← PC + 1`**（第2バイトを指すように更新）
- 次状態: `sFetch2Addr`

<!-- Note:
なぜ `MAR ← PC` と `IR ← Mem[MAR]` を別サイクルに分けるのか、ここが同期回路設計の超重要ポイントです。
`MAR` はフリップフロップ（`RegInit`）なので、`mar := pc` と書いた値が `mem.io.addr` に現れるのは「次のクロック立ち上がり後」です。
したがって、`sFetch1Addr` で `MAR` に `PC` を渡し、次の `sFetch1` で確定した `Mem[MAR]` を `IR` に取り込むことで、確実に正しいアドレスの命令語を読み出せます。
-->

---

## 9. 第1回の核心: Fetch2（`MDR` への取り込みとデコード）

Fetch2 も同様に、`MAR` へ第2バイトのアドレス（`PC`）を渡し、読み出したデータを **`MDR`** へ格納します。

### 状態 `sFetch2Addr`: Fetch2 アドレス設定
- `sFetch1` で `PC` はすでに `+1` され、第2バイトの番地を指している
- `marSel = 0` (`PC`), **`marEn = 1`**: クロックエッジで **`MAR ← PC`**
- 次状態: `sFetch2`

### 状態 `sFetch2`: Fetch2 第2バイト取り込みと命令デコード
- `MAR` には第2バイトのアドレスが入っており、`Din` に第2バイトが確定している
- `mdrSel = 0` (`Din`), **`mdrEn = 1`**: クロックエッジで **`MDR ← Din`**
- **命令デコード**: `sFetch1` で確定済みの `IR` の `OP` を見て、次状態（`sOpAddr` / `sStorePrep` / `sBranch`）へ分岐！
- **注意**: この時点では `PC` は `+1` しない（各実行状態で `+1` または分岐先へ更新する）

<!-- Note:
Fetch2 の動作です。
`sFetch2` に入った時点で、`IR` は前の `sFetch1` のエッジで確定済みなので、`IR(7, 4)` を使って安全に次状態へ分岐できます。
そして `sFetch2` の終わりのクロックエッジで、第2バイトが `MDR` に格納されます。
-->

---

## 10. Fetch動作のタイミングチャート

アドレス `0x00` に `0x10` (`LD G0, ...`)、`0x01` に `0x20`（オペランド）がある場合の波形イメージです。

```text
Cycle  :      0            1            2            3            4
State  : [sFetch1Addr] [ sFetch1  ] [sFetch2Addr] [ sFetch2  ] [ sOpAddr  ]
PC     :     0x00         0x00         0x01         0x01         0x01
MAR    :     ----         0x00         0x00         0x01         0x01
Din    :     ----         0x10         0x10         0x20         0x20
marEn  :      1            0            1            0            1 (EA)
irEn   :      0            1            0            0            0
mdrEn  :      0            0            0            1            0
pcP1   :      0            1            0            0            1
IR     :     ----         ----         0x10         0x10         0x10
MDR    :     ----         ----         ----         ----         0x20
```

- **確認**: Cycle 0 で `marEn=1` → Cycle 1 で `MAR=0x00`, `Din=0x10` が確定し `irEn=1` → Cycle 2 で `IR=0x10` が確定！
- 同様に Cycle 2 で `marEn=1` → Cycle 3 で `MAR=0x01`, `Din=0x20` が確定し `mdrEn=1` → Cycle 4 で `MDR=0x20` が確定！

<!-- Note:
このタイミングチャートをじっくり追ってみてください。
`MAR` に値が入ってから次のサイクルで `Din` が確定し、その次のサイクルで `IR` や `MDR` に確定する、という「同期レジスタの1サイクルのリズム」が完璧に揃っていることが分かります。
テストベンチでデバッグする際も、この波形と自分の出力を見比べるだけでバグの原因が一発で分かります。
-->

---

## 11. 制御信号一覧（全6回で使う主要信号）

Moore型FSMの原則に従い、制御信号はすべて **`WireDefault(false.B)`** で初期化し、各状態で必要な信号のみをアサートします。

| 制御信号 | ビット幅 | 役割 | 第1回での使用 |
| :--- | :---: | :--- | :---: |
| `marEn` | 1 bit | `MAR` への書き込みイネーブル | ◎ (`sFetch1Addr`, `sFetch2Addr`) |
| `marSel` | 1 bit | `MAR` 入力選択 (`0`: `PC`, `1`: `EA`) | ◎ (`0` を使用) |
| `irEn` | 1 bit | `IR` への取り込みイネーブル (`IR ← Din`) | ◎ (`sFetch1`) |
| `mdrEn` | 1 bit | `MDR` への取り込みイネーブル | ◎ (`sFetch2`) |
| `mdrSel` | 1 bit | `MDR` 入力選択 (`0`: `Din`, `1`: `RegRd`) | ◎ (`0` を使用) |
| `pcP1` | 1 bit | `PC` のインクリメント (`PC ← PC + 1`) | ◎ (`sFetch1` 等) |
| `grEn` / `memWen` | 各1 bit | 汎用レジスタ / メモリ書き込みイネーブル | 第2回〜 |
| `aluOutEn` / `flgEn` | 各1 bit | 演算結果レジスタ / フラグ更新イネーブル | 第2回・第3回〜 |
| `pcJmp` | 1 bit | `PC` への分岐先ロード (`PC ← EA`) | 第4回〜 |

<!-- Note:
全6回を通じて使用する制御信号の一覧です。
すべて「〜En」「〜Wen」「〜Sel」という標準的なハードウェア命名規則で統一しています。
第1回では上の6本を使ってFetchサイクルと状態遷移を駆動します。
-->

---

## 12. 実装に必要なChisel文法例: CPUの状態定義と遷移 (`ChiselEnum` / `switch`)

> 詳細の確認は **`Lab07/assignment1/FourStateFSM.scala`** を参照してください。

```scala
import chisel3._
import chisel3.util._

// 1. CPUの状態列挙体（基本11状態）の定義
object CpuState extends ChiselEnum {
  val sFetch1Addr, sFetch1, sFetch2Addr, sFetch2,
      sOpAddr, sOpRead, sExec, sWriteBack,
      sStorePrep, sStore, sBranch = Value
}

// 2. 状態レジスタの宣言（リセット時の初期状態を sFetch1Addr に指定）
val state = RegInit(CpuState.sFetch1Addr)

// 3. switch / is による状態ごとの制御と次状態遷移
switch(state) {
  is(CpuState.sFetch1Addr) {
    // 制御信号（marEn 等）の設定と次状態への遷移
  }
  is(CpuState.sFetch1) {
    // 制御信号（irEn, pcP1 等）の設定と次状態への遷移
  }
  // 以降、sFetch2Addr 〜 sBranch も同様に記述
}
```

<!-- Note:
ChiselでFSMを書くための基本文法のおさらいです。
`ChiselEnum` を使うと、第6回で不要な状態を削除するときにもコンパイラが参照漏れを検出してくれるため非常に安全です。
-->

---

## 13. 実装に必要なChisel文法例: ビットスライスと `WireDefault`

> 詳細の確認は **`Lab02`** の各課題および **`Lab01`** を参照してください。

```scala
// 1. 8ビット命令レジスタ IR から各フィールドを抽出（MSB, LSB の順）
val op = ir(7, 4)   // 上位4ビット (UInt(4.W))
val rd = ir(3, 2)   // 中位2ビット (UInt(2.W))
val rx = ir(1, 0)   // 下位2ビット (UInt(2.W))

// 2. 組合せ回路の制御信号は必ず WireDefault で初期化（ラッチ防止）
val marEn = WireDefault(false.B)
val irEn  = WireDefault(false.B)
val mdrEn = WireDefault(false.B)

// 3. ビットパターンとの一致比較（=== を使用。Scalaの == ではない！）
when(op === "h1".U(4.W)) {
  // OP が LD (0x1) のときの処理
}
```

<div class="warn">
<b>よくあるバグ</b>: ハードウェア信号の比較には <code>==</code> ではなく、必ず Chisel の等価演算子 <code>===</code>（不一致は <code>=/=</code>）を使うこと！
</div>

<!-- Note:
命令レジスタ `ir` から `op`, `rd`, `rx` を切り出すビットスライスと、`WireDefault` による透過ラッチ防止の基本文法です。
-->

---

## 14. 実装に必要なChisel文法例: `Opcode` 定数の宣言と利用方法

オペコードの数値をコード中に直書き（マジックナンバー化）するのを防ぐため、Scala の **`object`** に4ビット `UInt` 定数としてまとめて宣言します。

```scala
// 1. オペコード定数の宣言（ビット幅 4.W を明示して UInt リテラルを定義）
object Opcode {
  val LD     = "h1".U(4.W)
  val ST     = "h2".U(4.W)
  val ADD    = "h3".U(4.W)
  // SUB("h4"), AND("h6"), OR("h7"), XOR("h8"), JMP_JZ("hA") も同様に定義
}

// 2. 利用方法 A: switch / is による命令デコード（カンマ区切りで複数指定が可能）
switch(op) {
  is(Opcode.LD, Opcode.ADD, Opcode.SUB, Opcode.AND, Opcode.OR, Opcode.XOR) {
    // 共通の実行経路（sOpAddr）へ遷移
  }
  is(Opcode.ST) { /* sStorePrep へ遷移 */ }
}

// 3. 利用方法 B: 条件式での比較（=== / =/= を使用）
val isNotLd = (op =/= Opcode.LD)
```

<!-- Note:
配布スケルトン `Lab09/Cpu.scala` の先頭で定義されている `object Opcode` の書き方と使い方です。
`"h1".U(4.W)` は「16進数 `1` の4ビット符号なし整数（UInt）」を表します。
`object` にまとめておくことで、第1回の `Cpu` だけでなく第3回で作る `Alu` からも同じ `Opcode.ADD` 等の名前をそのまま参照でき、番号の打ち間違いを防げます。
また、Chisel の `is(...)` はカンマ区切りで複数の定数を並べられるため、`LD` とALU系5命令を1つのブロックに簡潔にまとめられます。
-->

---

## 15. 実装に必要なChisel文法例: `PC`・`MAR`・`IR`・`MDR` 更新とメモリ接続

> 詳細の確認は **`Lab03`**（カウンタ）および **`Lab08/assignment1/Memory256.scala`** を参照してください。

```scala
// 1. Cpu 内部: レジスタの宣言とイネーブル付き更新（メモリは外部ポート io.mem* 経由）
val pc  = RegInit(0.U(8.W))
val mar = RegInit(0.U(8.W))
val ir  = RegInit(0.U(8.W))
val mdr = RegInit(0.U(8.W))

when(pcP1)  { pc  := pc + 1.U }
when(marEn) { mar := pc }           // 第2回で Mux(marSel, ea, pc) へ拡張
when(irEn)  { ir  := io.memRdata }
when(mdrEn) { mdr := io.memRdata }  // 第2回で Mux(mdrSel, regRd, io.memRdata) へ拡張

io.memAddr  := mar
io.memWen   := memWen
io.memWdata := mdr
```

<!-- Note:
`pc`, `mar`, `ir`, `mdr` の宣言・更新と `Memory256` への接続の文法例です。
`mem.io.addr := mar` および `mem.io.wdata := mdr` と固定接続することで、メモリアクセスが必ず `MAR` / `MDR` 経由で行われることが構造的に保証されます。
-->

---

## 16. 実装に必要なChisel文法例: トップモジュール `TeCIO`（`Cpu` + `Memory256` + `resetSw`）

`Cpu` は内部にメモリを持たず、トップモジュール **`TeCIO`** から **`Cpu`** と **`Memory256`** を呼び出して接続します。また、正論理の **`resetSw`** で `Cpu` 内の全 `RegInit` を一括初期化します。

```scala
class TeCIO(val initHexFile: String = "mem_init.hex") extends Module {
  val io = IO(new Bundle {
    val resetSw = Input(Bool()) // 外部リセットボタン（正論理: 押すと true.B）
    val run     = Input(Bool()) // Runボタン（ステップ実行）
    // ... LED・デバッグ出力ポート
  })

  // OneHzGenerator, Cpu, Memory256 をそれぞれサブモジュールとして呼び出し
  val oneHz = Module(new OneHzGenerator(clkFreq))
  val cpu   = withReset(io.resetSw || reset.asBool) { Module(new Cpu) }
  val mem   = Module(new Memory256(initHexFile))

  // 1Hzパルス (io.en) および Cpu <-> Memory256 のバス接続
  cpu.io.en       := oneHz.io.oneHzPulse
  cpu.io.run      := io.run
  mem.io.addr     := cpu.io.memAddr
  mem.io.wen      := cpu.io.memWen
  mem.io.wdata    := cpu.io.memWdata
  cpu.io.memRdata := mem.io.rdata
}
```

- **メリット**: `Cpu` 本体は標準の `RegInit` のみで記述でき、テストベンチでの検証とFPGA実機動作を同じコードで両立できる。

<!-- Note:
FPGAのボタン（正論理の `resetSw`）からCPU全体をリセットする標準パターンです。
`withReset(io.resetSw) { Module(new Cpu) }` と書くことで、`Cpu` 内部のすべての `RegInit`（`pc = 0`, `mar = 0`, `ir = 0`, `mdr = 0`, `state = sFetch1Addr` など）が、`resetSw` が `true.B` のクロック立ち上がりエッジで一括初期化されます。
独立した初期化状態（`sInit` 等）を増やす必要がないため、状態遷移もシンプルに保てます。
-->

---

## 17. 配布スケルトンの構成と実装箇所

学生の皆さんには、以下の構成を持つ**CPU設計用スケルトンプロジェクト**を配布します。

- **`Cpu.scala`**:
  - 外部メモリポート（`memAddr/memWen/memWdata/memRdata`）と `io.en`（1Hzパルス）・`io.run` が定義済み。
  - **TODO 1**: `when(io.en)` 内で `switch(state)`（`sFetch1Addr` → `sFetch1` → `sFetch2Addr` → `sFetch2` と実行状態骨格）を実装
  - **TODO 2**: `pc`, `mar`, `ir`, `mdr` の更新ロジック（`io.memRdata` 参照）を実装
- **`TeCIO.scala` / `TeCIO.ucf` / `OneHzGenerator.scala` / `Memory256.scala`**: `OneHzGenerator`（1Hzパルス）＋ `Cpu` ＋ `Memory256` を接続するトップモジュールとTeCボード用ピン制約。
- **`CpuFetchSpec.scala`**: Fetchサイクル・ステップ実行・VCD波形出力を検証するテストベンチ。

<div class="box">
<b>デバッグのコツ</b>: テストベンチで 1サイクルごとに <code>state</code>・<code>pc</code>・<code>mar</code>・<code>ir</code>・<code>mdr</code> を <code>peek()</code> 表示し、スライド10のタイミングチャートと突き合わせよう。
</div>

<!-- Note:
第1回では、まだ実行状態（`sOpAddr`〜`sBranch`）の中身は空（`pcP1` だけして `sFetch1Addr` に戻るダミー遷移）で構いません。
まずは `MAR` に `PC` を渡し、`IR` と `MDR` に2バイト命令を連続して取り込み、`OP` に応じて分岐して戻ってくる心臓部の動きを完成させましょう。
-->

---

## 18. 第1回のまとめと設計チェックリスト

### 本日のまとめ
1. TeC7準拠の8ビットCPUを、**メモリアドレス=`MAR`・メモリデータ=`MDR`** の明確なレジスタ境界で設計した。
2. Fetch1（`sFetch1Addr` → `sFetch1`）で **`MAR ← PC` → `IR ← Mem[MAR]`**、Fetch2（`sFetch2Addr` → `sFetch2`）で **`MAR ← PC` → `MDR ← Mem[MAR]`** と命令デコードを行う。
3. 制御信号はすべて `WireDefault(false.B)` で初期化し、`en` / `wen` 命名で統一した。

### 演習前のセルフチェック
- [ ] なぜ `MAR ← PC` と `IR ← Mem[MAR]` を別サイクルに分ける必要があるか説明できるか？
- [ ] `mem.io.addr := mar` および `mem.io.wdata := mdr` と接続しているか？
- [ ] `IR` の `[7:4]` が `OP`、`[3:2]` が `Rd`、`[1:0]` が `Rx` であることを確認したか？

<!-- Note:
第1回のまとめです。
MARとMDRの役割と、1サイクルごとのレジスタ確定タイミングをしっかり押さえてから演習に入りましょう。
-->

---

## 19. 本日の演習課題（90分）

### 基本問題（必須・目安 45〜50分）
配布スケルトンの TODO を実装し、**MAR/MDR構成による状態遷移と2バイト命令Fetch** を完成させよ。
1. `CpuState`（`sFetch1Addr`, `sFetch1`, `sFetch2Addr`, `sFetch2`, `sOpAddr`, `sOpRead`, `sExec`, `sWriteBack`, `sStorePrep`, `sStore`, `sBranch`）を `ChiselEnum` で定義する。
2. `sFetch1Addr` で `MAR ← PC`、`sFetch1` で `IR ← Mem[MAR]` と `PC ← PC + 1`、`sFetch2Addr` で `MAR ← PC`、`sFetch2` で `MDR ← Mem[MAR]` を実装する。
3. `sFetch2` で `OP` をデコードして各実行状態へ遷移させ、実行状態の最後で `PC ← PC + 1` して `sFetch1Addr` へ戻る骨格を実装し、複数命令を連続フェッチできることをテストベンチで確認する。

### 発展問題（必須・目安 30〜35分）
- **ステップ実行機能の実装**: 外部入力 `io.run`（`Run` ボタン）を追加し、`sFetch1Addr` で毎回停止・待機させ、`io.run` の立ち上がりエッジ（`Lab08` で学んだ1クロックパルス検出）で1命令分だけ実行して再び `sFetch1Addr` で停止することをテストベンチで検証せよ。

<!-- Note:
それでは90分の演習を開始します。
困ったときは、自分の `Lab03`, `Lab07`, `Lab08` のコードを参照しながら進めてください。
-->
