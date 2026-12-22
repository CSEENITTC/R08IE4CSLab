import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuLdStSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "execute LD/ST and switch AddrLED/DataLED via breakSw and stepSw" in {
    test(new TeCIO("mem_init.hex", clkFreq = 2)).withAnnotations(Seq(WriteVcdAnnotation)) { dut =>
      def stepOneTick(): Unit = dut.clock.step(2)
      def stepTicks(n: Int): Unit = for (_ <- 0 until n) stepOneTick()

      dut.io.resetSw.poke(false.B)
      dut.io.breakSw.poke(false.B)
      dut.io.stepSw.poke(false.B)
      dut.io.run.poke(true.B)

      stepTicks(8) // LD G0, #0x42
      dut.io.g0.expect(0x42.U)

      stepTicks(6) // ST G0, 0x20

      stepTicks(8) // LD G1, 0x20
      dut.io.g1.expect(0x42.U)

      stepTicks(8) // LD G2, #0x02
      dut.io.g2.expect(0x02.U)

      stepTicks(6) // ST G0, 0x20, G2 -> Mem[0x22] = 0x42

      stepTicks(8) // LD SP, 0x20, G2 -> SP = 0x42
      dut.io.sp.expect(0x42.U)
      dut.io.pc.expect(0x0C.U)

      // breakSw / stepSw による AddrLED / DataLED 表示切替の確認 (負論理反転)
      dut.io.run.poke(false.B)

      // 00: AddrLED = PC (0x0C), DataLED = state (sFetch1Addr = 0x00)
      dut.io.breakSw.poke(false.B)
      dut.io.stepSw.poke(false.B)
      dut.io.addrLed.expect((~0x0C & 0xFF).U)
      dut.io.dataLed.expect((~0x00 & 0xFF).U)

      // 01: AddrLED = PC (0x0C), DataLED = IR (0x1E = LD SP, 0x20, G2)
      dut.io.breakSw.poke(false.B)
      dut.io.stepSw.poke(true.B)
      dut.io.addrLed.expect((~0x0C & 0xFF).U)
      dut.io.dataLed.expect((~0x1E & 0xFF).U)

      // 10: AddrLED = G0 (0x42), DataLED = G1 (0x42)
      dut.io.breakSw.poke(true.B)
      dut.io.stepSw.poke(false.B)
      dut.io.addrLed.expect((~0x42 & 0xFF).U)
      dut.io.dataLed.expect((~0x42 & 0xFF).U)

      // 11: AddrLED = G2 (0x02), DataLED = G3/SP (0x42)
      dut.io.breakSw.poke(true.B)
      dut.io.stepSw.poke(true.B)
      dut.io.addrLed.expect((~0x02 & 0xFF).U)
      dut.io.dataLed.expect((~0x42 & 0xFF).U)
    }
  }
}
