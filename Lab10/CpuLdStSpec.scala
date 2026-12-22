import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuLdStSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "execute LD/ST and switch AddrLED/DataLED via breakSw and stepSw" in {
    test(new TeCIO("mem_init.hex", clkFreq = 2)).withAnnotations(Seq(WriteVcdAnnotation)) { dut =>
      def stepOneTick(): Unit = dut.clock.step(2)
      def stepTicks(n: Int): Unit = for (_ <- 0 until n) stepOneTick()
      def expectLed(breakSw: Boolean, stepSw: Boolean, addr: Int, data: Int): Unit = {
        dut.io.breakSw.poke(breakSw.B)
        dut.io.stepSw.poke(stepSw.B)
        dut.io.addrLed.expect((~addr & 0xFF).U)
        dut.io.dataLed.expect((~data & 0xFF).U)
      }

      dut.io.resetSw.poke(false.B)
      dut.io.breakSw.poke(false.B)
      dut.io.stepSw.poke(false.B)
      dut.io.run.poke(true.B)

      stepTicks(8) // LD G0, #0x42
      expectLed(breakSw = true, stepSw = false, addr = 0x42, data = 0x00) // 10: G0=0x42, G1=0x00

      stepTicks(6) // ST G0, 0x20

      stepTicks(8) // LD G1, 0x20
      expectLed(breakSw = true, stepSw = false, addr = 0x42, data = 0x42) // 10: G0=0x42, G1=0x42

      stepTicks(8) // LD G2, #0x02
      expectLed(breakSw = true, stepSw = true, addr = 0x02, data = 0x00)  // 11: G2=0x02, SP=0x00

      stepTicks(6) // ST G0, 0x20, G2 -> Mem[0x22] = 0x42

      stepTicks(8) // LD SP, 0x20, G2 -> SP = 0x42
      dut.io.run.poke(false.B)

      // 4通りの breakSw / stepSw 表示切替を確認 (負論理反転)
      expectLed(breakSw = false, stepSw = false, addr = 0x0C, data = 0x00) // 00: PC=0x0C, state=sFetch1Addr(0)
      expectLed(breakSw = false, stepSw = true,  addr = 0x0C, data = 0x1E) // 01: PC=0x0C, IR=0x1E
      expectLed(breakSw = true,  stepSw = false, addr = 0x42, data = 0x42) // 10: G0=0x42, G1=0x42
      expectLed(breakSw = true,  stepSw = true,  addr = 0x02, data = 0x42) // 11: G2=0x02, G3/SP=0x42
    }
  }
}
