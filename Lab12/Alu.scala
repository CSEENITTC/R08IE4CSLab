import chisel3._
import chisel3.util._

object Opcode {
  val LD     = "h1".U(4.W)
  val ST     = "h2".U(4.W)
  val ADD    = "h3".U(4.W)
  val SUB    = "h4".U(4.W)
  val AND    = "h6".U(4.W)
  val OR     = "h7".U(4.W)
  val XOR    = "h8".U(4.W)
  val JMP_JZ = "hA".U(4.W)
}

// CPU設計 第3回 (Lab11): 8ビットALU (+& / -& 幅拡張演算) (リファレンス実装)
class Alu extends Module {
  val io = IO(new Bundle {
    val op  = Input(UInt(4.W))
    val inA = Input(UInt(8.W))
    val inB = Input(UInt(8.W))
    val out = Output(UInt(8.W))
    val c   = Output(Bool())
    val s   = Output(Bool())
    val z   = Output(Bool())
  })

  val res9 = WireDefault(0.U(9.W))
  res9 := io.inB

  switch(io.op) {
    is(Opcode.ADD) { res9 := io.inA +& io.inB }
    is(Opcode.SUB) { res9 := io.inA -& io.inB }
    is(Opcode.AND) { res9 := io.inA &  io.inB }
    is(Opcode.OR)  { res9 := io.inA |  io.inB }
    is(Opcode.XOR) { res9 := io.inA ^  io.inB }
  }

  val result8 = res9(7, 0)
  io.out := result8
  io.c   := res9(8)
  io.s   := result8(7)
  io.z   := (result8 === 0.U(8.W))
}
