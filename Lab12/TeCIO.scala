import chisel3._
import java.io.PrintWriter

// トップモジュール: Cpu と Memory256 を呼び出して接続する (Lab11〜Lab14 共通)
class TeCIO(val initHexFile: String = "mem_init.hex") extends Module {
  val io = IO(new Bundle {
    val resetSw = Input(Bool())
    val run     = Input(Bool())
    val addrLed = Output(UInt(8.W))
    val dataLed = Output(UInt(8.W))
    val pc      = Output(UInt(8.W))
    val g0      = Output(UInt(8.W))
    val g1      = Output(UInt(8.W))
    val g2      = Output(UInt(8.W))
    val sp      = Output(UInt(8.W))
    val flgC    = Output(Bool())
    val flgS    = Output(Bool())
    val flgZ    = Output(Bool())
    val state   = Output(CpuState())
  })

  val cpu = withReset(io.resetSw || reset.asBool) { Module(new Cpu) }
  val mem = Module(new Memory256(initHexFile))

  cpu.io.run      := io.run
  mem.io.addr     := cpu.io.memAddr
  mem.io.wen      := cpu.io.memWen
  mem.io.wdata    := cpu.io.memWdata
  cpu.io.memRdata := mem.io.rdata

  io.addrLed := ~cpu.io.pc
  io.dataLed := ~cpu.io.g0

  io.pc    := cpu.io.pc
  io.g0    := cpu.io.g0
  io.g1    := cpu.io.g1
  io.g2    := cpu.io.g2
  io.sp    := cpu.io.sp
  io.flgC  := cpu.io.flgC
  io.flgS  := cpu.io.flgS
  io.flgZ  := cpu.io.flgZ
  io.state := cpu.io.state
}

object VerilogGenerator extends App {
  val sv = _root_.circt.stage.ChiselStage.emitSystemVerilog(
    new TeCIO("mem_init.hex"),
    firtoolOpts = Array(
      "--disable-all-randomization",
      "--lowering-options=noAlwaysComb,disallowPackedArrays,disallowLocalVariables"
    )
  )
  new java.io.File("generated").mkdirs()
  val pw = new PrintWriter("generated/TeCIO.v")
  try {
    pw.println("`define ENABLE_INITIAL_MEM_")
    pw.print(sv)
  } finally {
    pw.close()
  }
}
