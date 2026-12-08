import chisel3._
import java.io.PrintWriter

// トップモジュール: Cpu と Memory256 を呼び出して接続する
class TeCIO(val initHexFile: String = "mem_init.hex") extends Module {
  val io = IO(new Bundle {
    val resetSw = Input(Bool())         // 外部リセットボタン (正論理)
    val run     = Input(Bool())         // Runボタン (ステップ実行)
    // TeCボードLED出力 (負論理反転)
    val addrLed = Output(UInt(8.W))
    val dataLed = Output(UInt(8.W))
    // テストベンチ観測用出力
    val pc      = Output(UInt(8.W))
    val mar     = Output(UInt(8.W))
    val ir      = Output(UInt(8.W))
    val mdr     = Output(UInt(8.W))
    val state   = Output(CpuState())
  })

  // 正論理 resetSw またはシステム reset で Cpu を初期化
  val cpu = withReset(io.resetSw || reset.asBool) {
    Module(new Cpu)
  }
  val mem = Module(new Memory256(initHexFile))

  // Cpu <-> Memory256 接続
  cpu.io.run      := io.run
  mem.io.addr     := cpu.io.memAddr
  mem.io.wen      := cpu.io.memWen
  mem.io.wdata    := cpu.io.memWdata
  cpu.io.memRdata := mem.io.rdata

  // TeCボードLED出力 (負論理)
  io.addrLed := ~cpu.io.mar
  io.dataLed := ~cpu.io.mdr

  // デバッグ出力
  io.pc    := cpu.io.pc
  io.mar   := cpu.io.mar
  io.ir    := cpu.io.ir
  io.mdr   := cpu.io.mdr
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
