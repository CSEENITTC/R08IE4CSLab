import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuLdStSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "execute LD and ST in immediate, direct, and indexed modes" in {
    test(new Cpu("mem_init.hex")) { dut =>
      dut.io.run.poke(true.B)

      // 1. LD G0, #0x42 (8 cycles)
      dut.clock.step(8)
      dut.io.g0.expect(0x42.U)

      // 2. ST G0, 0x20 (6 cycles)
      dut.clock.step(6)

      // 3. LD G1, 0x20 (8 cycles) -> Mem[0x20] = 0x42
      dut.clock.step(8)
      dut.io.g1.expect(0x42.U)

      // 4. LD G2, #0x02 (8 cycles)
      dut.clock.step(8)
      dut.io.g2.expect(0x02.U)

      // 5. ST G0, 0x20, G2 (6 cycles) -> Mem[0x22] = 0x42
      dut.clock.step(6)

      // 6. LD SP, 0x20, G2 (8 cycles) -> SP = Mem[0x22] = 0x42
      dut.clock.step(8)
      dut.io.sp.expect(0x42.U)
      dut.io.pc.expect(0x0C.U)
    }
  }
}
