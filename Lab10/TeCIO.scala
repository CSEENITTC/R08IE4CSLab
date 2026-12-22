import chisel3._
import chisel3.util._
import java.io.PrintWriter

// トップモジュール: OneHzGenerator + Cpu + Memory256 を接続し、breakSw / stepSw で LED 表示を切り替える (Lab10)
class TeCIO(val initHexFile: String = "mem_init.hex", val clkFreq: Int = 9000000) extends Module {
  val io = IO(new Bundle {
    val resetSw = Input(Bool())         // 外部リセットボタン (正論理: RESET_SW P120)
    val run     = Input(Bool())         // Runボタン (RUN_SW P16)
    val breakSw = Input(Bool())         // LED表示切替スイッチ上位 (BREAK_SW P14)
    val stepSw  = Input(Bool())         // LED表示切替スイッチ下位 (STEP_SW P15)
    // TeCボードLED出力 (負論理反転)
    val runLed  = Output(Bool())        // 1Hz点滅LED (RUN_LED P43)
    val addrLed = Output(UInt(8.W))     // ADDR_LED[7:0] (P94..P83)
    val dataLed = Output(UInt(8.W))     // DATA_LED[7:0] (P81..P58)
    // テストベンチ観測用出力
    val pc      = Output(UInt(8.W))
    val ir      = Output(UInt(8.W))
    val g0      = Output(UInt(8.W))
    val g1      = Output(UInt(8.W))
    val g2      = Output(UInt(8.W))
    val sp      = Output(UInt(8.W))
    val state   = Output(CpuState())
  })

  // 1. 1Hzパルス生成モジュール
  val oneHz = Module(new OneHzGenerator(clkFreq))
  oneHz.io.en    := true.B
  oneHz.io.clear := io.resetSw

  // 2. Cpu と Memory256 のインスタンス化
  val cpu = withReset(io.resetSw || reset.asBool) { Module(new Cpu) }
  val mem = Module(new Memory256(initHexFile))

  // 3. OneHzPulse -> Cpu.en および Cpu <-> Memory256 接続
  cpu.io.en       := oneHz.io.oneHzPulse
  cpu.io.run      := io.run
  mem.io.addr     := cpu.io.memAddr
  mem.io.wen      := cpu.io.memWen
  mem.io.wdata    := cpu.io.memWdata
  cpu.io.memRdata := mem.io.rdata

  // 4. TODO: breakSw / stepSw による AddrLED / DataLED 表示切替 (負論理反転: 0で点灯)
  //   00: AddrLED = PC,  DataLED = state
  //   01: AddrLED = PC,  DataLED = IR
  //   10: AddrLED = G0,  DataLED = G1
  //   11: AddrLED = G2,  DataLED = G3 (SP)
  val addrVal = WireDefault(cpu.io.pc)
  val dataVal = WireDefault(0.U(8.W))

  io.runLed  := ~oneHz.io.ledBlink
  io.addrLed := ~addrVal
  io.dataLed := ~dataVal

  // 5. デバッグ出力
  io.pc    := cpu.io.pc
  io.ir    := cpu.io.ir
  io.g0    := cpu.io.g0
  io.g1    := cpu.io.g1
  io.g2    := cpu.io.g2
  io.sp    := cpu.io.sp
  io.state := cpu.io.state
}

object VerilogGenerator extends App {
  val sv = _root_.circt.stage.ChiselStage.emitSystemVerilog(
    new TeCIO("mem_init.hex", clkFreq = 9000000),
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
