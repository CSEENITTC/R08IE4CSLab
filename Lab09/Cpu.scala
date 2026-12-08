import chisel3._
import chisel3.util._

// オペコード定数 (TeC7準拠 9命令)
object Opcode {
  val LD     = "h1".U(4.W)
  val ST     = "h2".U(4.W)
  val ADD    = "h3".U(4.W)
  val SUB    = "h4".U(4.W)
  val AND    = "h6".U(4.W)
  val OR     = "h7".U(4.W)
  val XOR    = "h8".U(4.W)
  val JMP_JZ = "hA".U(4.W)
}

// CPU設計 第1回 (Lab09): 状態遷移とFetch (スケルトン)
object CpuState extends ChiselEnum {
  // TODO 1: 基本11状態を定義してください
  // sFetch1Addr, sFetch1, sFetch2Addr, sFetch2,
  // sOpAddr, sOpRead, sExec, sWriteBack,
  // sStorePrep, sStore, sBranch
  val sFetch1Addr, sFetch1, sFetch2Addr, sFetch2,
      sOpAddr, sOpRead, sExec, sWriteBack,
      sStorePrep, sStore, sBranch = Value
}

class Cpu(val initHexFile: String = "mem_init.hex") extends Module {
  val io = IO(new Bundle {
    val run   = Input(Bool())         // Runボタン入力 (sFetch1Addr で true のとき1命令開始)
    val pc    = Output(UInt(8.W))     // デバッグ出力: PC
    val mar   = Output(UInt(8.W))     // デバッグ出力: MAR
    val ir    = Output(UInt(8.W))     // デバッグ出力: IR
    val mdr   = Output(UInt(8.W))     // デバッグ出力: MDR
    val state = Output(CpuState())    // デバッグ出力: 現在状態
  })

  // 256バイト非同期読み出しメモリ (アドレスは必ず MAR、書き込みデータは MDR)
  val mem = Module(new Memory256(initHexFile))

  // TODO 2: 状態レジスタ state と pc, mar, ir, mdr を RegInit で宣言してください
  val state = RegInit(CpuState.sFetch1Addr)
  val pc    = RegInit(0.U(8.W))
  val mar   = RegInit(0.U(8.W))
  val ir    = RegInit(0.U(8.W))
  val mdr   = RegInit(0.U(8.W))

  // IR フィールド分解
  val op = ir(7, 4)

  // 制御信号 (透過ラッチ防止のため必ず WireDefault で初期化)
  val marEn  = WireDefault(false.B)
  val irEn   = WireDefault(false.B)
  val mdrEn  = WireDefault(false.B)
  val pcP1   = WireDefault(false.B)
  val memWen = WireDefault(false.B)

  // メモリ接続 (MAR / MDR 経由)
  mem.io.addr  := mar
  mem.io.wen   := memWen
  mem.io.wdata := mdr

  // TODO 3: switch(state) を実装してください
  // - sFetch1Addr: io.run が true.B のとき marEn := true.B とし sFetch1 へ遷移
  // - sFetch1    : irEn := true.B, pcP1 := true.B とし sFetch2Addr へ遷移
  // - sFetch2Addr: marEn := true.B とし sFetch2 へ遷移
  // - sFetch2    : mdrEn := true.B とし、op に応じて sOpAddr / sStorePrep / sBranch へ遷移
  // - 実行状態   : 第1回ではダミー遷移として pcP1 を適切に行い sFetch1Addr へ戻す

  // TODO 4: marEn, irEn, mdrEn, pcP1 に応じたレジスタ更新を実装してください

  // デバッグ出力
  io.pc    := pc
  io.mar   := mar
  io.ir    := ir
  io.mdr   := mdr
  io.state := state
}
