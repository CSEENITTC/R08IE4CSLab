import chisel3._
import chisel3.util._

object CpuState extends ChiselEnum {
  val sFetch1Addr, sFetch1, sFetch2Addr, sFetch2,
      sOpAddr, sOpRead, sExec, sWriteBack,
      sStorePrep, sStore, sBranch = Value
}

// CPU設計 第3回 (Lab11): ALU統合とライトバック (スケルトン)
class Cpu(val initHexFile: String = "mem_init.hex") extends Module {
  val io = IO(new Bundle {
    val run   = Input(Bool())
    val pc    = Output(UInt(8.W))
    val g0    = Output(UInt(8.W))
    val g1    = Output(UInt(8.W))
    val g2    = Output(UInt(8.W))
    val sp    = Output(UInt(8.W))
    val flgC  = Output(Bool())
    val flgS  = Output(Bool())
    val flgZ  = Output(Bool())
    val state = Output(CpuState())
  })

  val mem = Module(new Memory256(initHexFile))
  val alu = Module(new Alu)

  val state     = RegInit(CpuState.sFetch1Addr)
  val pc        = RegInit(0.U(8.W))
  val mar       = RegInit(0.U(8.W))
  val ir        = RegInit(0.U(8.W))
  val mdr       = RegInit(0.U(8.W))
  val aluOutReg = RegInit(0.U(8.W))
  val regs      = RegInit(VecInit(Seq.fill(4)(0.U(8.W))))
  val flgC      = RegInit(false.B)
  val flgS      = RegInit(false.B)
  val flgZ      = RegInit(false.B)

  val op    = ir(7, 4)
  val rd    = ir(3, 2)
  val rx    = ir(1, 0)
  val isImm = (rx === 3.U(2.W))

  val regRd = regs(rd)
  val regRx = MuxLookup(rx, 0.U(8.W))(Seq(1.U -> regs(1), 2.U -> regs(2)))
  val ea    = mdr + regRx

  // TODO 1: alu.io.op, alu.io.inA, alu.io.inB を接続してください
  alu.io.op  := 0.U
  alu.io.inA := 0.U
  alu.io.inB := 0.U

  val marEn    = WireDefault(false.B)
  val marSel   = WireDefault(false.B)
  val irEn     = WireDefault(false.B)
  val mdrEn    = WireDefault(false.B)
  val mdrSel   = WireDefault(false.B)
  val pcP1     = WireDefault(false.B)
  val aluOutEn = WireDefault(false.B)
  val grEn     = WireDefault(false.B)
  val flgEn    = WireDefault(false.B)
  val memWen   = WireDefault(false.B)

  mem.io.addr  := mar
  mem.io.wen   := memWen
  mem.io.wdata := mdr

  // TODO 2: switch(state) を完成させ、sExec で aluOutEn := true.B および
  //         flgEn := (op =/= Opcode.LD) とし、sWriteBack で grEn := true.B にしてください
  // TODO 3: aluOutReg := alu.io.out、flgC/S/Z 更新、regs(rd) := aluOutReg を実装してください

  io.pc    := pc
  io.g0    := regs(0)
  io.g1    := regs(1)
  io.g2    := regs(2)
  io.sp    := regs(3)
  io.flgC  := flgC
  io.flgS  := flgS
  io.flgZ  := flgZ
  io.state := state
}
