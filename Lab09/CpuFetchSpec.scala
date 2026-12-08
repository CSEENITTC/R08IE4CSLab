import chisel3._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class CpuFetchSpec extends AnyFlatSpec with ChiselScalatestTester {
  it should "fetch 2-byte instructions via MAR/MDR and support step execution with run" in {
    test(new Cpu("mem_init.hex")) { dut =>
      // 初期状態は sFetch1Addr で停止 (run=false)
      dut.io.run.poke(false.B)
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.clock.step(2)
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0.U)

      // 命令1 (0x00: 13 42 = LD G0, #0x42) を1命令ステップ実行 (8サイクル)
      dut.io.run.poke(true.B)
      dut.clock.step(1) // sFetch1Addr -> sFetch1 (MAR=0x00)
      dut.io.run.poke(false.B)
      dut.io.state.expect(CpuState.sFetch1)
      dut.io.mar.expect(0x00.U)

      dut.clock.step(1) // sFetch1 -> sFetch2Addr (IR=0x13, PC=0x01)
      dut.io.state.expect(CpuState.sFetch2Addr)
      dut.io.ir.expect(0x13.U)
      dut.io.pc.expect(0x01.U)

      dut.clock.step(1) // sFetch2Addr -> sFetch2 (MAR=0x01)
      dut.io.state.expect(CpuState.sFetch2)
      dut.io.mar.expect(0x01.U)

      dut.clock.step(1) // sFetch2 -> sOpAddr (MDR=0x42)
      dut.io.state.expect(CpuState.sOpAddr)
      dut.io.mdr.expect(0x42.U)

      dut.clock.step(4) // sOpAddr -> sOpRead -> sExec -> sWriteBack -> sFetch1Addr
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0x02.U)

      // run=false のため次命令へ進まず停止し続ける
      dut.clock.step(2)
      dut.io.state.expect(CpuState.sFetch1Addr)

      // 命令2 (0x02: 20 20 = ST G0, 0x20) をステップ実行 (6サイクル)
      dut.io.run.poke(true.B)
      dut.clock.step(1)
      dut.io.run.poke(false.B)
      dut.clock.step(3) // sFetch2 -> sStorePrep
      dut.io.state.expect(CpuState.sStorePrep)
      dut.io.ir.expect(0x20.U)
      dut.io.mdr.expect(0x20.U)
      dut.clock.step(2) // sStorePrep -> sStore -> sFetch1Addr
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0x04.U)

      // 命令3 (0x04: A0 00 = JMP 0x00) をステップ実行 (5サイクル)
      dut.io.run.poke(true.B)
      dut.clock.step(1)
      dut.io.run.poke(false.B)
      dut.clock.step(3) // sFetch2 -> sBranch
      dut.io.state.expect(CpuState.sBranch)
      dut.io.ir.expect(0xA0.U)
      dut.io.mdr.expect(0x00.U)
      dut.clock.step(1) // sBranch -> sFetch1Addr
      dut.io.state.expect(CpuState.sFetch1Addr)
      dut.io.pc.expect(0x06.U)
    }
  }
}
