import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuFetchSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "fetch 2-byte instructions via TeCIO (Cpu + Memory256) and support step execution with run" in {
    test(new TeCIO("mem_init.hex")) { dut =>
      dut.io.resetSw.poke(false.B)
      dut.io.run.poke(false.B)
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.clock.step(2)
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0.U)

      // 命令1 (0x00: 13 42 = LD G0, #0x42) を1命令ステップ実行 (8サイクル)
      dut.io.run.poke(true.B)
      dut.clock.step(1)
      dut.io.run.poke(false.B)
      dut.io.state.expect(CpuState.sFetch1)
      dut.io.mar.expect(0x00.U)

      dut.clock.step(1)
      dut.io.state.expect(CpuState.sFetch2Addr)
      dut.io.ir.expect(0x13.U)
      dut.io.pc.expect(0x01.U)

      dut.clock.step(1)
      dut.io.state.expect(CpuState.sFetch2)
      dut.io.mar.expect(0x01.U)

      dut.clock.step(1)
      dut.io.state.expect(CpuState.sOpAddr)
      dut.io.mdr.expect(0x42.U)

      dut.clock.step(4)
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0x02.U)

      // 命令2 (0x02: 20 20 = ST G0, 0x20) をステップ実行 (6サイクル)
      dut.io.run.poke(true.B)
      dut.clock.step(1)
      dut.io.run.poke(false.B)
      dut.clock.step(3)
      dut.io.state.expect(CpuState.sStorePrep)
      dut.io.ir.expect(0x20.U)
      dut.io.mdr.expect(0x20.U)
      dut.clock.step(2)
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
