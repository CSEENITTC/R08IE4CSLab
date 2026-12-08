import chisel3._
import chisel3.util._

// CPU設計 第6回 (Lab14): 不要な状態の削除 (11状態 -> 8状態) (スケルトン)
// TODO 1: sFetch2Addr, sOpRead, sWriteBack を削除し 8状態にしてください
object CpuState extends ChiselEnum {
  val sFetch1Addr, sFetch1, sFetch2,
      sOpAddr, sExec,
      sStorePrep, sStore, sBranch = Value
}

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

  val state = RegInit(CpuState.sFetch1Addr)
  val pc    = RegInit(0.U(8.W))
  val mar   = RegInit(0.U(8.W))
  val ir    = RegInit(0.U(8.W))
  val mdr   = RegInit(0.U(8.W))
  val regs  = RegInit(VecInit(Seq.fill(4)(0.U(8.W))))
  val flgC  = RegInit(false.B)
  val flgS  = RegInit(false.B)
  val flgZ  = RegInit(false.B)

  val op     = ir(7, 4)
  val rd     = ir(3, 2)
  val rx     = ir(1, 0)
  val isImm  = (rx === 3.U(2.W))
  val isJmp  = (rd === 0.U(2.W))
  val isJz   = (rd === 1.U(2.W))
  val jmpCnd = isJmp || (isJz && flgZ)

  val regRd = regs(rd)
  val regRx = MuxLookup(rx, 0.U(8.W))(Seq(1.U -> regs(1), 2.U -> regs(2)))
  val ea    = mdr + regRx

  // TODO 2: Alu.inB にバイパスMUX (Mux(isImm, mdr, mem.io.rdata)) を接続してください
  alu.io.op  := op
  alu.io.inA := regRd
  alu.io.inB := mdr

  // TODO 3: marSel を 2ビット (0: pc, 1: pc+1, 2: ea) に拡張し、
  //         sFetch1 で MAR <- PC+1 先読み -> 直接 sFetch2 へ遷移
  // TODO 4: sFetch2 で pcP1 := true.B に統一し、即値なら sOpAddr をスキップして直接 sExec へ遷移
  // TODO 5: aluOutReg を削除し、sExec で regs(rd) := alu.io.out を直接書き戻す
  val marEn  = WireDefault(false.B)
  val marSel = WireDefault(0.U(2.W))
  val irEn   = WireDefault(false.B)
  val mdrEn  = WireDefault(false.B)
  val mdrSel = WireDefault(false.B)
  val pcP1   = WireDefault(false.B)
  val pcJmp  = WireDefault(false.B)
  val grEn   = WireDefault(false.B)
  val flgEn  = WireDefault(false.B)
  val memWen = WireDefault(false.B)

  mem.io.addr  := mar
  mem.io.wen   := memWen
  mem.io.wdata := mdr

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
