import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuOptSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "compute sum(1..5) = 15 in exactly 119 cycles via TeCIO" in {
    test(new TeCIO("mem_init.hex")) { dut =>
      dut.io.resetSw.poke(false.B)
      dut.io.run.poke(true.B)

      var cycles = 0
      val maxCycles = 200
      while (!(dut.io.pc.peekInt() == 0x10 && dut.io.state.peek() == CpuState.sFetch1Addr) && cycles < maxCycles) {
        dut.clock.step(1)
        cycles += 1
      }

      println(s"[Lab14 Optimized 8-state] Sum(1..5) completed in $cycles cycles, G0 = ${dut.io.g0.peekInt()}")
      assert(cycles == 119, s"Expected 119 cycles, got $cycles")
      dut.io.g0.expect(15.U)
      dut.io.g1.expect(0.U)
      dut.io.flgZ.expect(true.B)
    }
  }
}
