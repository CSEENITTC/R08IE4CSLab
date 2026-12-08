import chisel3._
import chisel3.util.experimental.loadMemoryFromFileInline

// 256バイト 非同期読み出しメモリ (第8回 Lab08 で実装した Memory256 と同一仕様)
class Memory256(val initHexFile: String = "mem_init.hex") extends Module {
  val io = IO(new Bundle {
    val addr  = Input(UInt(8.W))
    val wen   = Input(Bool())
    val wdata = Input(UInt(8.W))
    val rdata = Output(UInt(8.W))
  })

  val mem = Mem(256, UInt(8.W))

  if (initHexFile.trim().nonEmpty) {
    loadMemoryFromFileInline(mem, initHexFile)
  }

  when(io.wen) {
    mem(io.addr) := io.wdata
  }

  io.rdata := mem(io.addr)
}
