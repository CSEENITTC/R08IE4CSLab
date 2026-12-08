import chisel3._
import chisel3.util._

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

object CpuState extends ChiselEnum {
  val sFetch1Addr, sFetch1, sFetch2Addr, sFetch2,
      sOpAddr, sOpRead, sExec, sWriteBack,
      sStorePrep, sStore, sBranch = Value
}

// CPU設計 第1回 (Lab09): CPUコア単体（メモリはトップモジュール TeCIO に配置）(スケルトン)
class Cpu extends Module {
  val io = IO(new Bundle {
    // 制御入力
    val run      = Input(Bool())
    // 外部メモリ (Memory256) 接続ポート
    val memAddr  = Output(UInt(8.W))
    val memWen   = Output(Bool())
    val memWdata = Output(UInt(8.W))
    val memRdata = Input(UInt(8.W))
    // デバッグ出力
    val pc       = Output(UInt(8.W))
    val mar      = Output(UInt(8.W))
    val ir       = Output(UInt(8.W))
    val mdr      = Output(UInt(8.W))
    val state    = Output(CpuState())
  })

  val state = RegInit(CpuState.sFetch1Addr)
  val pc    = RegInit(0.U(8.W))
  val mar   = RegInit(0.U(8.W))
  val ir    = RegInit(0.U(8.W))
  val mdr   = RegInit(0.U(8.W))

  val op = ir(7, 4)

  val marEn  = WireDefault(false.B)
  val irEn   = WireDefault(false.B)
  val mdrEn  = WireDefault(false.B)
  val pcP1   = WireDefault(false.B)
  val memWen = WireDefault(false.B)

  // TODO 1: switch(state) で sFetch1Addr -> sFetch1 -> sFetch2Addr -> sFetch2 と
  //         各実行状態の遷移骨格を実装してください
  // TODO 2: pcP1, marEn, irEn, mdrEn に応じたレジスタ更新 (io.memRdata を参照) を実装してください

  io.memAddr  := mar
  io.memWen   := memWen
  io.memWdata := mdr

  io.pc    := pc
  io.mar   := mar
  io.ir    := ir
  io.mdr   := mdr
  io.state := state
}
