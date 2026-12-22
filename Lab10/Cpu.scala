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

// CPU設計 第2回 (Lab10): Load / Store 命令の実装 (スケルトン・1Hzパルス en イネーブル対応)
class Cpu extends Module {
  val io = IO(new Bundle {
    val en       = Input(Bool())         // 1Hzパルス (OneHzGenerator.io.oneHzPulse)
    val run      = Input(Bool())
    val memAddr  = Output(UInt(8.W))
    val memWen   = Output(Bool())
    val memWdata = Output(UInt(8.W))
    val memRdata = Input(UInt(8.W))
    val pc       = Output(UInt(8.W))
    val mar      = Output(UInt(8.W))
    val ir       = Output(UInt(8.W))
    val mdr      = Output(UInt(8.W))
    val g0       = Output(UInt(8.W))
    val g1       = Output(UInt(8.W))
    val g2       = Output(UInt(8.W))
    val sp       = Output(UInt(8.W))
    val state    = Output(CpuState())
  })

  val state     = RegInit(CpuState.sFetch1Addr)
  val pc        = RegInit(0.U(8.W))
  val mar       = RegInit(0.U(8.W))
  val ir        = RegInit(0.U(8.W))
  val mdr       = RegInit(0.U(8.W))
  val aluOutReg = RegInit(0.U(8.W))
  val regs      = RegInit(VecInit(Seq.fill(4)(0.U(8.W))))

  val op    = ir(7, 4)
  val rd    = ir(3, 2)
  val rx    = ir(1, 0)
  val isImm = (rx === 3.U(2.W))

  // TODO 1: regRd, regRx (MuxLookup: 1->G1, 2->G2, default->0), ea (mdr + regRx) を定義
  val regRd = regs(rd)
  val regRx = WireDefault(0.U(8.W))
  val ea    = WireDefault(0.U(8.W))

  val marEn    = WireDefault(false.B)
  val marSel   = WireDefault(false.B)
  val irEn     = WireDefault(false.B)
  val mdrEn    = WireDefault(false.B)
  val mdrSel   = WireDefault(false.B)
  val pcP1     = WireDefault(false.B)
  val aluOutEn = WireDefault(false.B)
  val grEn     = WireDefault(false.B)
  val memWen   = WireDefault(false.B)

  // TODO 2: when(io.en) の中で switch(state) に LD / ST 制御を実装
  // TODO 3: レジスタ更新 (io.memRdata を参照) を実装

  io.memAddr  := mar
  io.memWen   := memWen
  io.memWdata := mdr

  io.pc    := pc
  io.mar   := mar
  io.ir    := ir
  io.mdr   := mdr
  io.g0    := regs(0)
  io.g1    := regs(1)
  io.g2    := regs(2)
  io.sp    := regs(3)
  io.state := state
}
