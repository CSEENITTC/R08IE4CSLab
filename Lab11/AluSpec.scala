import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class AluSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "compute ADD, SUB, AND, OR, XOR, and LD pass-through with accurate C, S, Z flags" in {
    test(new Alu) { dut =>
      def check(op: UInt, a: Int, b: Int, expOut: Int, expC: Boolean, expS: Boolean, expZ: Boolean): Unit = {
        dut.io.op.poke(op)
        dut.io.inA.poke(a.U(8.W))
        dut.io.inB.poke(b.U(8.W))
        dut.io.out.expect(expOut.U(8.W))
        dut.io.c.expect(expC.B)
        dut.io.s.expect(expS.B)
        dut.io.z.expect(expZ.B)
      }

      // ADD 境界値
      check(Opcode.ADD, 0x03, 0x05, 0x08, expC = false, expS = false, expZ = false)
      check(Opcode.ADD, 0xFF, 0x01, 0x00, expC = true,  expS = false, expZ = true)
      check(Opcode.ADD, 0x7F, 0x01, 0x80, expC = false, expS = true,  expZ = false)

      // SUB 境界値
      check(Opcode.SUB, 0x05, 0x05, 0x00, expC = false, expS = false, expZ = true)
      check(Opcode.SUB, 0x00, 0x01, 0xFF, expC = true,  expS = true,  expZ = false)

      // 論理演算
      check(Opcode.AND, 0xF0, 0x0F, 0x00, expC = false, expS = false, expZ = true)
      check(Opcode.OR,  0xF0, 0x0F, 0xFF, expC = false, expS = true,  expZ = false)
      check(Opcode.XOR, 0xAA, 0xAA, 0x00, expC = false, expS = false, expZ = true)

      // LD スルー
      check(Opcode.LD,  0x12, 0x34, 0x34, expC = false, expS = false, expZ = false)
    }
  }
}
