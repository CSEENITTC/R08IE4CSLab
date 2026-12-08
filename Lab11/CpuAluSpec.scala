import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuAluSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "execute ADD, SUB, AND, OR, XOR with writeback and preserve flags on LD via TeCIO" in {
    test(new TeCIO("mem_init.hex")) { dut =>
      dut.io.resetSw.poke(false.B)
      dut.io.run.poke(true.B)

      dut.clock.step(8) // LD G0, #0x03
      dut.io.g0.expect(0x03.U)

      dut.clock.step(8) // ADD G0, #0x05 -> 0x08
      dut.io.g0.expect(0x08.U)
      dut.io.flgZ.expect(false.B)

      dut.clock.step(8) // SUB G0, #0x08 -> 0x00, Z=1
      dut.io.g0.expect(0x00.U)
      dut.io.flgZ.expect(true.B)

      dut.clock.step(8) // LD G1, #0xF0 -> Z=1 preserved!
      dut.io.g1.expect(0xF0.U)
      dut.io.flgZ.expect(true.B)

      dut.clock.step(8) // OR G1, #0x0F -> 0xFF, S=1
      dut.io.g1.expect(0xFF.U)
      dut.io.flgS.expect(true.B)

      dut.clock.step(8) // AND G1, #0x0F -> 0x0F, S=0
      dut.io.g1.expect(0x0F.U)
      dut.io.flgS.expect(false.B)

      dut.clock.step(8) // XOR G1, #0x0F -> 0x00, Z=1
      dut.io.g1.expect(0x00.U)
      dut.io.flgZ.expect(true.B)
    }
  }
}
