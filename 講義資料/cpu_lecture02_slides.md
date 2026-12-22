---
marp: true
theme: default
paginate: true
header: "CPU設計 第2回: LoadとStore命令の実装"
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

# CPU設計 第2回: LoadとStore命令の実装
### 〜汎用レジスタ・実効アドレス計算・MAR/MDR経由のメモリアクセス〜

<br>

- **資料作成者**: Hideaki YANAGISAWA
- **講義時間**: 60分 / **演習時間**: 90分
- **対象**: CPU設計 第1回 修了者
- **本日のアジェンダ**:
  1. 前回（第1回: FetchとMAR/MDR）の復習
  2. `LD` 命令と `ST` 命令のアーキテクチャ仕様
  3. 汎用レジスタ群（`G0, G1, G2, SP`）の設計
  4. 実効アドレス（Effective Address: `EA`）の計算回路
  5. `LD` 命令のサイクル別動作（`sOpAddr` → `sOpRead` → `sExec`）
  6. `ST` 命令のサイクル別動作（`sStorePrep` → `sStore`）
  7. 実機デバッグ用LED表示切替（`break_sw` / `step_sw`）
  8. 実装に必要なChisel文法例と配布スケルトンの確認

<!-- Note:
CPU設計の第2回へようこそ。
前回は `MAR` に `PC` を渡し、`IR` と `MDR` へ2バイト命令を読み出すFetchサイクルを完成させました。
今回は、汎用レジスタとメモリの間でデータを読み書きする **Load (`LD`)** 命令と **Store (`ST`)** 命令を、`MAR` と `MDR` を使って実装します。
-->

---

## 1. 前回の復習と本日のゴール

### 第1回で完成させたもの
- `sFetch1Addr` → `sFetch1`: `MAR ← PC` → `IR ← Mem[MAR]`, `PC ← PC + 1`
- `sFetch2Addr` → `sFetch2`: `MAR ← PC` → `MDR ← Mem[MAR]`, `OP` デコード

### 第2回（本日）のゴール
前回はダミー遷移だった実行状態のうち、以下の2経路に**データパスと制御論理**を実装する。
1. **`LD` 命令 (`OP = 0x1`)**: `sOpAddr` → `sOpRead` → `sExec` → `sWriteBack` でメモリ（`MAR`/`MDR` 経由）または即値から汎用レジスタへ取り込む。
2. **`ST` 命令 (`OP = 0x2`)**: `sStorePrep` → `sStore` で `MAR ← EA`、`MDR ← Reg[Rd]` と設定し、`Mem[MAR] ← MDR` でメモリへ書き込む。

<!-- Note:
ここで作る `sOpAddr` → `sOpRead` のオペランド読み出し経路は、次回（第3回）の `ADD`〜`XOR` 命令でもそのまま共通で使えます。
-->

---

## 2. `LD` 命令と `ST` 命令の仕様

| 命令 | `OP` (`IR[7:4]`) | `Rd` (`IR[3:2]`) | `Rx` (`IR[1:0]`) | 動作 |
| :--- | :---: | :---: | :---: | :--- |
| **`LD`** | `0001` (`0x1`) | 書き込み先レジスタ | `00`: 直接<br>`01`: `G1` 修飾<br>`10`: `G2` 修飾<br>`11`: 即値 | `Rx ≠ 11`: `Reg[Rd] ← Mem[EA]`<br>`Rx == 11`: `Reg[Rd] ← MDR` |
| **`ST`** | `0010` (`0x2`) | 読み出し元レジスタ | `00`: 直接<br>`01`: `G1` 修飾<br>`10`: `G2` 修飾 | `Mem[EA] ← Reg[Rd]`<br>（※ `Rx == 11` 即値は不可） |

- **重要**: `LD` 命令はデータ転送命令であり、フラグレジスタ（`C, S, Z`）は**変更しない**（第3回で重要になる仕様）。
- **重要**: `ST` 命令では書き込み先アドレスが必要なため、`Rx == 11`（即値）は使用しない。

<!-- Note:
`LD` と `ST` の仕様確認です。
どちらも `Rd` フィールドで対象となる汎用レジスタを指定しますが、`LD` では書き込み先、`ST` では読み出し元となります。
-->

---

## 3. 汎用レジスタ群（`G0, G1, G2, SP`）の設計

TeC7の汎用レジスタは **4本 × 8ビット** で構成されます。

| `Rd` / `Rx` 番号 | レジスタ名 | 役割 |
| :---: | :---: | :--- |
| `00` (0) | **`G0`** | 汎用レジスタ 0 |
| `01` (1) | **`G1`** | 汎用レジスタ 1 / インデックスレジスタ |
| `10` (2) | **`G2`** | 汎用レジスタ 2 / インデックスレジスタ |
| `11` (3) | **`SP`** | 汎用レジスタ 3（スタックポインタ兼用） |

### 必要なポート構成（非同期2読み出し・同期1書き込み）
- **読み出し1 (`regRd`)**: `Rd` で指定されたレジスタ値を即時読み出し（`ST` の `MDR` 格納データ、第3回のALU入力に使用）
- **読み出し2 (`regRx`)**: `Rx` に応じたインデックス値を即時読み出し（`EA` 計算に使用）
- **書き込み**: `grEn === true.B` のとき、クロックエッジで `regs(rd)` を更新

<!-- Note:
汎用レジスタ4本は、`RegInit(VecInit(Seq.fill(4)(0.U(8.W))))` として実装すると、`regs(rd)` で読み書きが完結し、デバッグ出力（`G0`〜`SP`）も簡単に取り出せます。
-->

---

## 4. 実効アドレス（Effective Address: `EA`）の計算回路

`sFetch2` の終了時点で、命令の第2バイトは **`MDR`** に格納されています。
したがって、実効アドレス `EA` は **`MDR` にインデックスレジスタの値を加算** して求めます。

$$\text{EA} = \text{MDR} + \text{RegRx} \pmod{256}$$

### `RegRx` の選択規則（`Rx = IR[1:0]` に基づく組合せ論理）
| `Rx` | `RegRx` の値 | 計算される `EA` |
| :---: | :---: | :--- |
| `00` | `0.U(8.W)` | `MDR + 0 = MDR`（直接アドレス） |
| `01` | `G1` | `MDR + G1`（`G1` インデックス修飾） |
| `10` | `G2` | `MDR + G2`（`G2` インデックス修飾） |
| `11` | `0.U(8.W)`（未使用） | —（即値モードでは `EA` でメモリを読まない） |

- **ポイント**: `Rx = 00` で `0` を選ぶMUXを組めば、直接アドレスもインデックス修飾も**1つの8ビット加算器**で統一できる！

<!-- Note:
実効アドレス `EA` の計算回路です。
`sFetch2` で第2バイトが `MDR` に入っているため、次の状態（`sOpAddr` や `sStorePrep`）に入った瞬間には `ea = mdr + regRx` がすでに確定しており、そのまま `MAR` に取り込むことができます。
-->

---

## 5. データパス全体像（第2回拡張後）

第1回のFetchデータパスに、**汎用レジスタ群・`EA` 加算器・`aluOutReg`・`MAR`/`MDR` 入力MUX** を追加します。

<p align="center"><img src="figures/cpu_lecture02_datapath.svg" width="760"></p>

<!-- Note:
`MAR` の入力は `marSel` で `PC` か `EA` を選び、`MDR` の入力は `mdrSel` で `mem.io.rdata` か `regRd` を選びます。
メモリへの接続は常に `mem.io.addr := mar` と `mem.io.wdata := mdr` のまま一切変わりません！
-->

---

## 6. `LD` 命令のサイクル別動作（直接・インデックスモード）

例: `LD G0, 0x20`（`OP=0x1, Rd=00, Rx=00`, 第2バイト `0x20`）。メモリ `0x20` 番地に `0xAB` があるとする。

1. **`sFetch1Addr` → `sFetch1`**: `MAR ← PC` → `IR ← 0x10`, `PC ← PC + 1`
2. **`sFetch2Addr` → `sFetch2`**: `MAR ← PC` → `MDR ← 0x20`, `OP == 0x1` なので `sOpAddr` へ
3. **`sOpAddr`**:
   - `marSel = 1` (`EA`), **`marEn = 1`**: `MAR ← EA` (`0x20 + 0 = 0x20`)
   - **`pcP1 = 1`**: `PC ← PC + 1`（第2バイト分を進める） → `sOpRead`
4. **`sOpRead`**:
   - `MAR = 0x20` により `mem.io.rdata = 0xAB` が確定している
   - `Rx ≠ 11`（非即値）なので `mdrSel = 0`, **`mdrEn = 1`**: **`MDR ← 0xAB`**（`MDR` をアドレスからデータへ上書き） → `sExec`
5. **`sExec`**（演算／転送結果の保存）:
   - **`aluOutEn = 1`**: `aluOutReg ← MDR` (`0xAB`)（第3回でALU出力へ接続） → `sWriteBack`
6. **`sWriteBack`**（汎用レジスタへの書き戻し）:
   - **`grEn = 1`**: `regs(0)` (`G0`) `← aluOutReg` (`0xAB`) → `sFetch1Addr`（計 **8サイクル**）

<!-- Note:
`LD` 命令（直接モード）の8サイクル動作です。
`sOpAddr` で `MAR` に `EA` を入れ、`sOpRead` で `Mem[MAR]` を `MDR` に取り込み、`sExec` で結果を `aluOutReg` に保存し、`sWriteBack` で汎用レジスタ `G0` に書き戻します。
第3回でALUを追加したときも、まったく同じ `sExec` → `sWriteBack` の流れをそのまま共有できます。
-->

---

## 7. `LD` 命令のサイクル別動作（即値モード: `Rx = 11`）

例: `LD G1, #0x05`（`OP=0x1, Rd=01, Rx=11`, 第2バイト `0x05`）。

1. **`sFetch1Addr` → `sFetch1`**: `IR ← 0x17`, `PC ← PC + 1`
2. **`sFetch2Addr` → `sFetch2`**: **`MDR ← 0x05`** → `sOpAddr`
3. **`sOpAddr`**: `pcP1 = 1`（`PC ← PC + 1`） → `sOpRead`
4. **`sOpRead`**:
   - **`Rx == 11`（即値モード）なので `mdrEn = 0`！**
   - もし `mdrEn = 1` にしてしまうと、`MDR` の即値 `0x05` が `Mem[0x05]` の中身で壊されてしまう！
   - そのまま `sExec` へ遷移
5. **`sExec` → `sWriteBack`**:
   - `sExec` で **`aluOutEn = 1`**（`aluOutReg ← MDR`）、`sWriteBack` で **`grEn = 1`**（`regs(1)` (`G1`) `← aluOutReg` (`0x05`)） → `sFetch1Addr`

<div class="box">
<b>第6回への伏線</b>: 即値モードでは <code>sOpAddr</code> も <code>sOpRead</code> もメモリを使っていません！第6回でこれらの不要な状態を一気に削除して高速化します。
</div>

<!-- Note:
即値モードの最大の注意点です。
`sOpRead` で `mdrEn` を有効にする条件は必ず `!isImm`（即値モードでないこと）にしてください。
-->

---

## 8. `ST` 命令のサイクル別動作（`MAR` と `MDR` の同時準備）

例: `ST G0, 0x30, G1`（`OP=0x2, Rd=00, Rx=01`, 第2バイト `0x30`）。`G0 = 0xAB`, `G1 = 0x02` とする。

1. **`sFetch1Addr` → `sFetch1`**: `IR ← 0x21`, `PC ← PC + 1`
2. **`sFetch2Addr` → `sFetch2`**: `MDR ← 0x30`, `OP == 0x2` なので `sStorePrep` へ
3. **`sStorePrep`**（`MAR` と `MDR` へ同時に値をセット！）:
   - `marSel = 1` (`EA`), **`marEn = 1`**: `MAR ← EA` (`MDR + G1 = 0x30 + 0x02 = 0x32`)
   - `mdrSel = 1` (`regRd`), **`mdrEn = 1`**: `MDR ← regRd` (`G0 = 0xAB`)
   - **重要**: 同期レジスタのため、現在の `MDR` (`0x30`) で `EA` を計算して `MAR` に取り込みつつ、同じエッジで `MDR` を `0xAB` に上書きできる！
   - 次状態: `sStore`
4. **`sStore`**:
   - `MAR = 0x32`, `MDR = 0xAB` が確定済み！
   - **`memWen = 1`**: `Mem[MAR] ← MDR`（同期書き込み）
   - **`pcP1 = 1`**: `PC ← PC + 1` → `sFetch1Addr`（計 **6サイクル**）

<!-- Note:
`ST` 命令の `sStorePrep` 状態は、同期順序回路の素晴らしさを実感できるポイントです。
同じクロック立ち上がりエッジで、「今の `MDR` (`0x30`) を使って計算した `EA` (`0x32`)」を `MAR` に入れながら、同時に `MDR` には書き込みデータ `G0` (`0xAB`) を上書きできます。
そして次の `sStore` で `memWen = 1` にすれば、`Mem[MAR] ← MDR` が確実に完了します。
-->

---

## 9. `LD` / `ST` 実行時の制御信号まとめ

第1回と第2回を合わせた各状態での制御信号の真理値表です（空欄は `0` / `false`）。

| 状態 | `marEn` | `marSel` | `irEn` | `mdrEn` | `mdrSel` | `pcP1` | `aluOutEn` | `grEn` | `memWen` | 次状態 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **`sFetch1Addr`** | `run` | `0` (`PC`) | | | | | | | | `run ? sFetch1 : 待機` |
| **`sFetch1`** | | | `1` | | | `1` | | | | `sFetch2Addr` |
| **`sFetch2Addr`** | `1` | `0` (`PC`) | | | | | | | | `sFetch2` |
| **`sFetch2`** | | | | `1` | `0` (`Din`) | | | | | `OP` に応じて分岐 |
| **`sOpAddr`** | `1` | `1` (`EA`) | | | | `1` | | | | `sOpRead` |
| **`sOpRead`** | | | | `!isImm` | `0` (`Din`) | | | | | `sExec` |
| **`sExec`** | | | | | | | `1` | | | `sWriteBack` |
| **`sWriteBack`** | | | | | | | | `1` | | `sFetch1Addr` |
| **`sStorePrep`** | `1` | `1` (`EA`) | | `1` | `1` (`regRd`) | | | | | `sStore` |
| **`sStore`** | | | | | | `1` | | | `1` | `sFetch1Addr` |

<!-- Note:
この制御真理値表が第2回の設計図そのものです。
すべての制御信号がデフォルト `false.B` で初期化され、各状態で必要な信号だけが `true.B` になります。
-->

---

## 10. 実装に必要なChisel文法例: `Vec` による汎用レジスタ配列

> 詳細の確認は **`Lab03`** および **`Lab08/assignment2/RegisterFile8x8.scala`** を参照してください。

```scala
// 1. 4本の8ビット汎用レジスタ (G0, G1, G2, SP) を0初期化して宣言
val regs = RegInit(VecInit(Seq.fill(4)(0.U(8.W))))

// 2. Rd (UInt(2.W)) による非同期読み出し
val regRd = regs(rd)

// 3. grEn による同期書き込み
when(grEn) {
  regs(rd) := wbData
}

// 4. 固定インデックスによる G1 / G2 の直接参照（インデックス修飾用）
val g1 = regs(1)
val g2 = regs(2)
```

<!-- Note:
汎用レジスタ4本を `VecInit` で宣言するパターンです。
`regs(rd)` の1行で読み出しも書き込みも完結するため、非常に見通しの良いコードになります。
-->

---

## 11. 実装に必要なChisel文法例: `MuxLookup` と `Mux`

> 詳細の確認は **`Lab02`**（マルチプレクサとデコーダ）を参照してください。

```scala
import chisel3.util.MuxLookup

// 1. Rx によるインデックスレジスタ選択 (MuxLookup)
val regRx = MuxLookup(rx, 0.U(8.W))(Seq(
  1.U -> regs(1),   // G1
  2.U -> regs(2)    // G2
))

// 2. 実効アドレス EA の8ビット加算
val ea = mdr + regRx

// 3. MAR / MDR の入力選択 (2入力 Mux)
when(marEn) { mar := Mux(marSel, ea, pc) }
when(mdrEn) { mdr := Mux(mdrSel, regRd, mem.io.rdata) }
```

<div class="warn">
<b>Chiselのバージョン注意</b>: Chisel 6系では <code>MuxLookup(key, default)(Seq(...))</code> のカリー化形式を使用します（<code>Lab02</code> の記法に合わせること）。
</div>

<!-- Note:
`regRx` の選択、`ea` の計算、`mar` / `mdr` の入力選択MUXの文法例です。
`Rx = 00` や `11` のときはデフォルト値 `0.U(8.W)` が選ばれるため、`ea = mdr + 0 = mdr` となります。
-->

---

## 12. 実装に必要なChisel文法例: 条件付き制御信号と書き戻し配線

> 詳細の確認は **`Lab02`** および **`Lab07`** を参照してください。

```scala
// 1. 即値モード判定と条件付き mdrEn
val isImm = (rx === 3.U(2.W))

switch(state) {
  is(CpuState.sOpRead) {
    mdrEn  := !isImm       // 即値モード以外のときのみ Mem[MAR] を MDR へ取り込む
    mdrSel := false.B      // Din を選択
    state  := CpuState.sExec
  }
}

// 2. 演算・転送結果の一時保存レジスタと書き戻し（第3回で ALU 出力へ差し替え）
val aluOutReg = RegInit(0.U(8.W))
when(aluOutEn) { aluOutReg := mdr }
when(grEn)     { regs(rd)  := aluOutReg }
```

<!-- Note:
第3回でALUを追加するとき、`wbData` を `alu.io.out` に差し替えるだけでスムーズに拡張できます。
-->

---

## 13. 実機デバッグ用LED表示切替（`break_sw` / `step_sw`）

汎用レジスタ（`G0`〜`G3`）が加わるため、トップモジュール `TeCIO` では **`break_sw`**（`P14`）と **`step_sw`**（`P15`）の2ビットで `AddrLED` と `DataLED` の表示内容を切り替えます。

| `break_sw` (`P14`) | `step_sw` (`P15`) | 選択値 | `AddrLED` 表示 | `DataLED` 表示 |
| :---: | :---: | :---: | :--- | :--- |
| `0` | `0` | **`00`** | `PC` | `state`（状態番号） |
| `0` | `1` | **`01`** | `PC` | `IR` |
| `1` | `0` | **`10`** | `G0` | `G1` |
| `1` | `1` | **`11`** | `G2` | `G3`（`SP`） |

```scala
// 文法例: 2つのスイッチを連結し、MuxLookup で表示信号を選択（TeCボードLEDは負論理なので ~ で反転）
val ledSel = Cat(io.breakSw, io.stepSw)
val addrVal = MuxLookup(ledSel, cpu.io.pc)(Seq(
  "b00".U -> cpu.io.pc,   "b01".U -> cpu.io.pc,
  "b10".U -> cpu.io.g0,   "b11".U -> cpu.io.g2
))
// DataLED 側も同様に state.asUInt / ir / g1 / g3(sp) を選択し、~addrVal / ~dataVal で出力
```

<!-- Note:
第2回からは汎用レジスタが4本増えるため、FPGA実機上で `PC`・`state`・`IR` だけでなく `G0`〜`G3`（`G3` は `SP` と同一）の中身もLEDで確認できるようにします。
`break_sw`（上位ビット: P14）と `step_sw`（下位ビット: P15）を `Cat(io.breakSw, io.stepSw)` で2ビットに連結し、`MuxLookup` で `AddrLED` と `DataLED` に出す値を切り替えます。
`state` は `ChiselEnum` 型なので、8ビットLEDへ出す際は `.asUInt` で `UInt` に変換する点と、TeCボードのLEDは負論理（0で点灯）なので最後に `~` でビット反転する点を忘れないでください。
-->

---

## 14. 配布スケルトンの拡張ポイント

第1回のコードをベースに、第2回では以下の TODO 箇所を実装します。

1. **汎用レジスタの追加**: `regs`（4本 × 8ビット）を宣言し、デバッグ出力（`io.g0`, `io.g1`, `io.g2`, `io.sp`）へ接続。
2. **実効アドレス回路**: `regRx` 選択MUXと `ea = mdr + regRx` を追加。
3. **`MAR` / `MDR` 入力MUXの拡張**:
   - `mar` 更新時に `Mux(marSel, ea, pc)` を使用
   - `mdr` 更新時に `Mux(mdrSel, regRd, mem.io.rdata)` を使用
4. **制御部の拡張**:
   - `sOpAddr` / `sOpRead` / `sExec` / `sWriteBack`（`LD` 経路）の制御信号を設定
   - `sStorePrep` / `sStore`（`ST` 経路）の制御信号を設定
5. **`TeCIO` のLED表示切替**: `break_sw` / `step_sw` に応じて `AddrLED` / `DataLED` の出力を切り替え。

<!-- Note:
スケルトンの拡張ポイント5点です。
スライド9の制御真理値表とスライド13のLED切替表を見ながら、1つずつ丁寧に実装してください。
-->

---

## 15. 動作検証用プログラムの例（ハンドアセンブル）

テストベンチで確認するミニプログラムの例です（`mem_init.hex` に記述）。

| アドレス | 機械語 (Hex) | アセンブリ相当 | 期待される動作 |
| :---: | :---: | :--- | :--- |
| `0x00` | `13`, `42` | `LD G0, #0x42` | `G0 ← 0x42`（即値ロード） |
| `0x02` | `20`, `20` | `ST G0, 0x20` | `Mem[0x20] ← 0x42`（直接ストア） |
| `0x04` | `14`, `20` | `LD G1, 0x20` | `G1 ← Mem[0x20]` (`0x42`)（直接ロード） |
| `0x06` | `1B`, `02` | `LD G2, #0x02` | `G2 ← 0x02`（インデックス用即値） |
| `0x08` | `22`, `20` | `ST G0, 0x20, G2` | `Mem[0x20 + 0x02] = Mem[0x22] ← 0x42` |

- **確認のコツ**: `0x13` = `OP(0001) | Rd(00:G0) | Rx(11:即値)`、`0x22` = `OP(0010) | Rd(00:G0) | Rx(10:G2修飾)`。

<!-- Note:
テストベンチ用の機械語プログラム例です。
`LD` は8サイクル、`ST` は6サイクルなので、5命令（`LD` 3回 + `ST` 2回）は計 $8 \times 3 + 6 \times 2 = 36$ サイクルで完了します。
-->

---

## 16. よくあるバグとトラブルシューティング

| 症状 | 考えられる原因 | チェック箇所 |
| :--- | :--- | :--- |
| 即値 `LD G0, #5` で変な値が入る | `sOpRead` で `mdrEn` が `true.B` のまま | `mdrEn := !isImm` になっているか？ |
| `ST` でメモリに `0x00` やアドレスが書かれる | `sStorePrep` で `mdrSel` が `false.B` のまま | `mdrSel := true.B`（`regRd` 選択）か？ |
| `ST` でメモリの `PC` 番地が壊れる | `sStorePrep` で `marSel` が `false.B` のまま | `marSel := true.B`（`ea` 選択）か？ |
| インデックス修飾で `G0` が足される | `Rx = 00` で `regs(0)` を選んでいる | `Rx = 00` は `0.U`、`01` は `G1`、`10` は `G2`！ |

<!-- Note:
第2回で最も多い4つのバグです。特に `sStorePrep` での `marSel` と `mdrSel` の両方とも `true.B` にする点を確認してください。
-->

---

## 17. 第2回のまとめと設計チェックリスト

### 本日のまとめ
1. 汎用レジスタ4本（`G0, G1, G2, SP`）を `VecInit` で構築し、実効アドレス `EA = MDR + RegRx` を実装した。
2. `LD`（`sOpAddr` → `sOpRead` → `sExec` → `sWriteBack`: 8サイクル）と `ST`（`sStorePrep` → `sStore`: 6サイクル）を `MAR` / `MDR` 経由で実装した。
3. `sStorePrep` で `MAR ← EA` と `MDR ← regRd` を同一エッジで同時設定する同期レジスタの挙動を習得した。
4. `TeCIO` で `break_sw` / `step_sw` による `AddrLED` / `DataLED` の4モード表示切替を設計した。

### 演習前のセルフチェック
- [ ] `LD` の即値モード (`Rx = 11`) で `MDR` が上書きされない設計になっているか？
- [ ] `ST` の `sStorePrep` で `marEn`, `marSel`, `mdrEn`, `mdrSel` のすべてが `true.B` か？
- [ ] `mem.io.addr := mar` および `mem.io.wdata := mdr` の原則が保たれているか？
- [ ] `break_sw` / `step_sw` の4通り（`00`〜`11`）で `AddrLED` / `DataLED` が正しく切り替わるか？

<!-- Note:
第2回のまとめです。
これでメモリとレジスタの間で自由にデータを転送できるようになりました。次回はいよいよALUを組み込みます。
-->

---

## 18. 本日の演習課題（90分）

### 基本問題（必須・目安 45〜50分）
配布スケルトンに **`LD` 命令と `ST` 命令** および **LED表示切替** を実装し、テストベンチで動作を検証せよ。
1. 汎用レジスタ `G0`, `G1`, `G2`, `SP`（4本 × 8ビット）を実装する。
2. 実効アドレス計算回路 `EA = MDR + RegRx` と `MAR` / `MDR` の入力MUXを実装する。
3. `LD`（即値モード・直接モード）および `ST`（直接モード）を実装し、テストプログラム（即値ロード → メモリへストア → 別レジスタへロード）がパスすることを確認する。
4. `TeCIO` に `break_sw` / `step_sw` による `AddrLED` / `DataLED` の表示切替（`00`: `PC`/`state`, `01`: `PC`/`IR`, `10`: `G0`/`G1`, `11`: `G2`/`G3`）を実装する。

### 発展問題（必須・目安 30〜35分）
- インデックス修飾モード（`Rx = 01: G1`, `Rx = 10: G2`）を用いて、メモリ番地 `0x20`〜`0x22` に配置された3バイトのデータを `0x30`〜`0x32` へコピーする機械語プログラムを作成し、テストベンチで全3バイトのコピー成功を検証せよ。

<!-- Note:
それでは90分の演習を開始します。
まずは基本問題で「即値ロード → ストア → 直接ロード」が通ることを確認してから、発展問題の配列コピーに挑戦しましょう。
-->
