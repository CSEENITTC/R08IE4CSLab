import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuAluSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "execute ADD, SUB, AND, OR, XOR with writeback and preserve flags on LD" in {
    test(new Cpu("mem_init.hex")) { dut =>
      dut.io.run.poke(true.B)

      // 0x00: LD G0, #0x03 (8)
      dut.clock.step(8)
      dut.io.g0.expect(0x03.U)

      // 0x02: ADD G0, #0x05 (8) -> G0=0x08, Z=0
      dut.clock.step(8)
      dut.io.g0.expect(0x08.U)
      dut.io.flgZ.expect(false.B)

      // 0x04: SUB G0, #0x08 (8) -> G0=0x00, Z=1
      dut.clock.step(8)
      dut.io.g0.expect(0x00.U)
      dut.io.flgZ.expect(true.B)

      // 0x06: LD G1, #0xF0 (8) -> G1=0xF0, 重要: LDではZ=1が保持される！
      dut.clock.step(8)
      dut.io.g1.expect(0xF0.U)
      dut.io.flgZ.expect(true.B)

      // 0x08: OR G1, #0x0F (8) -> G1=0xFF, S=1, Z=0
      dut.clock.step(8)
      dut.io.g1.expect(0xFF.U)
      dut.io.flgS.expect(true.B)
      dut.io.flgZ.expect(false.B)

      // 0x0A: AND G1, #0x0F (8) -> G1=0x0F, S=0, Z=0
      dut.clock.step(8)
      dut.io.g1.expect(0x0F.U)
      dut.io.flgS.expect(false.B)

      // 0x0C: XOR G1, #0x0F (8) -> G1=0x00, Z=1
      dut.clock.step(8)
      dut.io.g1.expect(0x00.U)
      dut.io.flgZ.expect(true.B)
    }
  }
}
