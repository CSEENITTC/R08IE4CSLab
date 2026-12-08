import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class AssemblerSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "assemble sum5.t7 with forward/backward labels and run it on Cpu to get 15" in {
    val mem = TecAssembler.assembleFile("sum5.t7", "mem_init_assembled.hex")

    // 先頭命令とジャンプ命令のエンコード結果を検証
    assert(mem(0x00) == 0x13 && mem(0x01) == 0x00, "LD G0, #0")
    assert(mem(0x02) == 0x17 && mem(0x03) == 0x05, "LD G1, #5")
    assert(mem(0x0A) == 0xA4 && mem(0x0B) == 0x0E, "JZ done (forward ref -> 0x0E)")
    assert(mem(0x0C) == 0xA0 && mem(0x0D) == 0x04, "JMP loop (backward ref -> 0x04)")

    // アセンブル結果の hex をそのまま自作 CPU で実行 (一貫テスト)
    test(new Cpu("mem_init_assembled.hex")) { dut =>
      dut.io.run.poke(true.B)
      var cycles = 0
      while (!(dut.io.pc.peekInt() == 0x10 && dut.io.state.peek() == CpuState.sFetch1Addr) && cycles < 250) {
        dut.clock.step(1)
        cycles += 1
      }
      println(s"[Lab13 E2E] Assembled sum5.t7 ran in $cycles cycles, G0 = ${dut.io.g0.peekInt()}")
      assert(cycles == 177)
      dut.io.g0.expect(15.U)
    }
  }
}
