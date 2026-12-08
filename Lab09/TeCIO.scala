import chisel3._
import java.io.PrintWriter

// トップモジュール: OneHzGenerator + Cpu + Memory256 を接続し、FPGAボード上で1秒ごとに動作確認可能にする
class TeCIO(val initHexFile: String = "mem_init.hex", val clkFreq: Int = 9000000) extends Module {
  val io = IO(new Bundle {
    val resetSw = Input(Bool())         // 外部リセットボタン (正論理: RESET_SW P120)
    val run     = Input(Bool())         // Runボタン (RUN_SW P16)
    // TeCボードLED出力 (負論理反転)
    val runLed  = Output(Bool())        // 1Hz点滅LED (RUN_LED P43)
    val addrLed = Output(UInt(8.W))     // MAR表示LED (ADDR_LED[7:0] P94..P83)
    val dataLed = Output(UInt(8.W))     // IR/MDR表示LED (DATA_LED[7:0] P81..P58)
    // テストベンチ観測用出力
    val pc      = Output(UInt(8.W))
    val mar     = Output(UInt(8.W))
    val ir      = Output(UInt(8.W))
    val mdr     = Output(UInt(8.W))
    val state   = Output(CpuState())
  })

  // 1. 1Hzパルス生成モジュール (9MHz -> 1秒ごとに oneHzPulse をアサート)
  val oneHz = Module(new OneHzGenerator(clkFreq))
  oneHz.io.en    := true.B
  oneHz.io.clear := io.resetSw

  // 2. Cpu と Memory256 のインスタンス化
  val cpu = withReset(io.resetSw || reset.asBool) {
    Module(new Cpu)
  }
  val mem = Module(new Memory256(initHexFile))

  // 3. OneHzPulse -> Cpu.tick および Cpu <-> Memory256 接続
  cpu.io.tick     := oneHz.io.oneHzPulse
  cpu.io.run      := io.run
  mem.io.addr     := cpu.io.memAddr
  mem.io.wen      := cpu.io.memWen
  mem.io.wdata    := cpu.io.memWdata
  cpu.io.memRdata := mem.io.rdata

  // 4. TeCボードLED出力 (負論理反転: 0で点灯)
  // Fetch2以降はMDR、それ以外はIRを表示してLEDでフェッチ内容を目視確認可能にする
  val showMdr = (cpu.io.state === CpuState.sOpAddr) ||
                (cpu.io.state === CpuState.sStorePrep) ||
                (cpu.io.state === CpuState.sBranch)
  io.runLed  := ~oneHz.io.ledBlink
  io.addrLed := ~cpu.io.mar
  io.dataLed := ~Mux(showMdr, cpu.io.mdr, cpu.io.ir)

  // 5. デバッグ出力
  io.pc    := cpu.io.pc
  io.mar   := cpu.io.mar
  io.ir    := cpu.io.ir
  io.mdr   := cpu.io.mdr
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
