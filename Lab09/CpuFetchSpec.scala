import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuFetchSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "fetch 2-byte instructions driven by OneHzGenerator pulse via TeCIO" in {
    // シミュレーション高速化のため clkFreq = 2 (2クロックに1回 oneHzPulse 発生) で検証
    test(new TeCIO("mem_init.hex", clkFreq = 2)).withAnnotations(Seq(WriteVcdAnnotation)) { dut =>
      def stepOneTick(): Unit = dut.clock.step(2)

      dut.io.resetSw.poke(false.B)
      dut.io.run.poke(false.B)
      dut.io.state.expect(CpuState.sFetch1Addr)
      stepOneTick()
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0.U)

      // 命令1 (0x00: 13 42 = LD G0, #0x42) を 1Hz パルスで 1ステートずつ実行 (8 tick)
      dut.io.run.poke(true.B)
      stepOneTick() // sFetch1Addr -> sFetch1 (MAR=0x00)
      dut.io.run.poke(false.B)
      dut.io.state.expect(CpuState.sFetch1)
      dut.io.mar.expect(0x00.U)

      stepOneTick() // sFetch1 -> sFetch2Addr (IR=0x13, PC=0x01)
      dut.io.state.expect(CpuState.sFetch2Addr)
      dut.io.ir.expect(0x13.U)
      dut.io.pc.expect(0x01.U)

      stepOneTick() // sFetch2Addr -> sFetch2 (MAR=0x01)
      dut.io.state.expect(CpuState.sFetch2)
      dut.io.mar.expect(0x01.U)

      stepOneTick() // sFetch2 -> sOpAddr (MDR=0x42)
      dut.io.state.expect(CpuState.sOpAddr)
      dut.io.mdr.expect(0x42.U)

      // 残り4 tick (sOpAddr -> sOpRead -> sExec -> sWriteBack -> sFetch1Addr)
      for (_ <- 0 until 4) stepOneTick()
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0x02.U)

      // 命令2 (0x02: 20 20 = ST G0, 0x20) を 1Hz パルスで 1命令実行 (6 tick)
      dut.io.run.poke(true.B)
      stepOneTick()
      dut.io.run.poke(false.B)
      for (_ <- 0 until 3) stepOneTick() // sFetch2 -> sStorePrep
      dut.io.state.expect(CpuState.sStorePrep)
      dut.io.ir.expect(0x20.U)
      dut.io.mdr.expect(0x20.U)
      for (_ <- 0 until 2) stepOneTick() // sStorePrep -> sStore -> sFetch1Addr
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0x04.U)

      // resetSw (正論理) で初期化されることを確認
      dut.io.resetSw.poke(true.B)
      dut.clock.step(1)
      dut.io.resetSw.poke(false.B)
      dut.io.pc.expect(0.U)
      dut.io.state.expect(CpuState.sFetch1Addr)
    }
  }
}
