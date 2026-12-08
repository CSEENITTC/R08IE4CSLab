import chisel3._
import chisel3.util._

// オペコード定数 (TeC7準拠 9命令)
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

// CPU設計 第3回 (Lab11): 8ビットALU (+& / -& 幅拡張演算) (スケルトン)
class Alu extends Module {
  val io = IO(new Bundle {
    val op  = Input(UInt(4.W))
    val inA = Input(UInt(8.W))
    val inB = Input(UInt(8.W))
    val out = Output(UInt(8.W))
    val c   = Output(Bool()) // Carry / Borrow
    val s   = Output(Bool()) // Sign (MSB)
    val z   = Output(Bool()) // Zero
  })

  // TODO 1: WireDefault(0.U(9.W)) で res9 を宣言し、デフォルトで io.inB を代入 (LD スルー)
  // TODO 2: switch(io.op) で ADD (+&), SUB (-&), AND (&), OR (|), XOR (^) を実装
  // TODO 3: io.out, io.c, io.s, io.z を res9 から抽出して出力
  io.out := 0.U(8.W)
  io.c   := false.B
  io.s   := false.B
  io.z   := false.B
}
