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

// CPU設計 第2回 (Lab10): Load / Store 命令の実装 (スケルトン)
class Cpu(val initHexFile: String = "mem_init.hex") extends Module {
  val io = IO(new Bundle {
    val run   = Input(Bool())
    val pc    = Output(UInt(8.W))
    val mar   = Output(UInt(8.W))
    val ir    = Output(UInt(8.W))
    val mdr   = Output(UInt(8.W))
    val g0    = Output(UInt(8.W))
    val g1    = Output(UInt(8.W))
    val g2    = Output(UInt(8.W))
    val sp    = Output(UInt(8.W))
    val state = Output(CpuState())
  })

  val mem = Module(new Memory256(initHexFile))

  val state     = RegInit(CpuState.sFetch1Addr)
  val pc        = RegInit(0.U(8.W))
  val mar       = RegInit(0.U(8.W))
  val ir        = RegInit(0.U(8.W))
  val mdr       = RegInit(0.U(8.W))
  val aluOutReg = RegInit(0.U(8.W))

  // TODO 1: 汎用レジスタ群 regs (4本 × 8ビット: G0, G1, G2, SP) を RegInit(VecInit(...)) で宣言してください
  val regs = RegInit(VecInit(Seq.fill(4)(0.U(8.W))))

  val op    = ir(7, 4)
  val rd    = ir(3, 2)
  val rx    = ir(1, 0)
  val isImm = (rx === 3.U(2.W))

  // TODO 2: regRd, regRx (MuxLookup: 1->G1, 2->G2, default->0), ea (mdr + regRx) を定義してください
  val regRd = regs(rd)
  val regRx = WireDefault(0.U(8.W))
  val ea    = WireDefault(0.U(8.W))

  // 制御信号
  val marEn    = WireDefault(false.B)
  val marSel   = WireDefault(false.B) // false: pc, true: ea
  val irEn     = WireDefault(false.B)
  val mdrEn    = WireDefault(false.B)
  val mdrSel   = WireDefault(false.B) // false: mem.io.rdata, true: regRd
  val pcP1     = WireDefault(false.B)
  val aluOutEn = WireDefault(false.B)
  val grEn     = WireDefault(false.B)
  val memWen   = WireDefault(false.B)

  mem.io.addr  := mar
  mem.io.wen   := memWen
  mem.io.wdata := mdr

  // TODO 3: switch(state) に LD (sOpAddr -> sOpRead -> sExec -> sWriteBack) と
  //         ST (sStorePrep -> sStore) の制御を実装してください
  // TODO 4: marEn (marSel対応), mdrEn (mdrSel対応), aluOutEn, grEn に応じたレジスタ更新を実装してください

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
