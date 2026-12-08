import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuLdStSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "execute LD and ST in immediate, direct, and indexed modes via TeCIO" in {
    test(new TeCIO("mem_init.hex")) { dut =>
      dut.io.resetSw.poke(false.B)
      dut.io.run.poke(true.B)

      dut.clock.step(8) // LD G0, #0x42
      dut.io.g0.expect(0x42.U)

      dut.clock.step(6) // ST G0, 0x20

      dut.clock.step(8) // LD G1, 0x20
      dut.io.g1.expect(0x42.U)

      dut.clock.step(8) // LD G2, #0x02
      dut.io.g2.expect(0x02.U)

      dut.clock.step(6) // ST G0, 0x20, G2 -> Mem[0x22] = 0x42

      dut.clock.step(8) // LD SP, 0x20, G2 -> SP = 0x42
      dut.io.sp.expect(0x42.U)
      dut.io.pc.expect(0x0C.U)
    }
  }
}
