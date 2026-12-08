import chisel3._
import chisel3.util._

object CpuState extends ChiselEnum {
  val sFetch1Addr, sFetch1, sFetch2Addr, sFetch2,
      sOpAddr, sOpRead, sExec, sWriteBack,
      sStorePrep, sStore, sBranch = Value
}

// CPU設計 第4回 (Lab12): 全9命令完成版 CPU (リファレンス実装)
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

  alu.io.op  := op
  alu.io.inA := regRd
  alu.io.inB := mdr

  val marEn    = WireDefault(false.B)
  val marSel   = WireDefault(false.B)
  val irEn     = WireDefault(false.B)
  val mdrEn    = WireDefault(false.B)
  val mdrSel   = WireDefault(false.B)
  val pcP1     = WireDefault(false.B)
  val pcJmp    = WireDefault(false.B)
  val aluOutEn = WireDefault(false.B)
  val grEn     = WireDefault(false.B)
  val flgEn    = WireDefault(false.B)
  val memWen   = WireDefault(false.B)

  mem.io.addr  := mar
  mem.io.wen   := memWen
  mem.io.wdata := mdr

  switch(state) {
    is(CpuState.sFetch1Addr) {
      when(io.run) { marEn := true.B; marSel := false.B; state := CpuState.sFetch1 }
    }
    is(CpuState.sFetch1) {
      irEn := true.B; pcP1 := true.B; state := CpuState.sFetch2Addr
    }
    is(CpuState.sFetch2Addr) {
      marEn := true.B; marSel := false.B; state := CpuState.sFetch2
    }
    is(CpuState.sFetch2) {
      mdrEn := true.B; mdrSel := false.B
      switch(op) {
        is(Opcode.LD, Opcode.ADD, Opcode.SUB, Opcode.AND, Opcode.OR, Opcode.XOR) {
          state := CpuState.sOpAddr
        }
        is(Opcode.ST)     { state := CpuState.sStorePrep }
        is(Opcode.JMP_JZ) { state := CpuState.sBranch }
      }
    }
    is(CpuState.sOpAddr) {
      marEn := true.B; marSel := true.B; pcP1 := true.B; state := CpuState.sOpRead
    }
    is(CpuState.sOpRead) {
      mdrEn := !isImm; mdrSel := false.B; state := CpuState.sExec
    }
    is(CpuState.sExec) {
      aluOutEn := true.B
      flgEn    := (op =/= Opcode.LD)
      state    := CpuState.sWriteBack
    }
    is(CpuState.sWriteBack) {
      grEn  := true.B
      state := CpuState.sFetch1Addr
    }
    is(CpuState.sStorePrep) {
      marEn := true.B; marSel := true.B; mdrEn := true.B; mdrSel := true.B; state := CpuState.sStore
    }
    is(CpuState.sStore) {
      memWen := true.B; pcP1 := true.B; state := CpuState.sFetch1Addr
    }
    is(CpuState.sBranch) {
      pcJmp := jmpCnd
      pcP1  := !jmpCnd
      state := CpuState.sFetch1Addr
    }
  }

  when(pcJmp)    { pc        := ea }
    .elsewhen(pcP1) { pc     := pc + 1.U }
  when(marEn)    { mar       := Mux(marSel, ea, pc) }
  when(irEn)     { ir        := mem.io.rdata }
  when(mdrEn)    { mdr       := Mux(mdrSel, regRd, mem.io.rdata) }
  when(aluOutEn) { aluOutReg := alu.io.out }
  when(grEn)     { regs(rd)  := aluOutReg }
  when(flgEn) {
    flgC := alu.io.c
    flgS := alu.io.s
    flgZ := alu.io.z
  }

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
