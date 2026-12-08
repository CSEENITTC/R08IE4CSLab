import scala.collection.mutable
import scala.io.Source
import java.io.PrintWriter

// CPU設計 第5回 (Lab13): TeC7準拠 9命令 2パスアセンブラ (スケルトン)
object TecAssembler {
  case class ParsedLine(lineNo: Int, label: Option[String], mnemonic: Option[String], operands: Seq[String])

  // TODO 1: 1行を解析し、コメント(;)除去・ラベル(:)抽出・ニモニックとオペランド分割を行う
  def parseLine(raw: String, lineNo: Int): ParsedLine = {
    ParsedLine(lineNo, None, None, Seq.empty)
  }

  // TODO 2: Pass 1 (ロケーションカウンタ lc を進めながらシンボルテーブルを構築)
  def pass1(lines: Seq[ParsedLine]): Map[String, Int] = {
    Map.empty
  }

  // TODO 3: Pass 2 (9命令の OP/Rd/Rx エンコード・ラベル解決・ORG/DC/DS 処理を行い 256バイト配列を返す)
  def pass2(lines: Seq[ParsedLine], symbols: Map[String, Int]): Array[Int] = {
    Array.fill(256)(0)
  }

  def assembleLines(rawLines: Seq[String]): Array[Int] = {
    val parsed  = rawLines.zipWithIndex.map { case (l, idx) => parseLine(l, idx + 1) }
    val symbols = pass1(parsed)
    pass2(parsed, symbols)
  }

  // TODO 4: 256バイトの配列を1行2桁大文字16進数でファイル出力する
  def writeHex(memory: Array[Int], outputPath: String): Unit = {
    val pw = new PrintWriter(outputPath)
    try {
      for (b <- memory) {
        pw.println(f"${b & 0xFF}%02X")
      }
    } finally {
      pw.close()
    }
  }

  def assembleFile(inputPath: String, outputPath: String): Array[Int] = {
    val src   = Source.fromFile(inputPath)
    val lines = try src.getLines().toList finally src.close()
    val mem   = assembleLines(lines)
    writeHex(mem, outputPath)
    mem
  }

  def main(args: Array[String]): Unit = {
    val inFile  = if (args.nonEmpty) args(0) else "sum5.t7"
    val outFile = if (args.length > 1) args(1) else "mem_init.hex"
    assembleFile(inFile, outFile)
    println(s"Assembled $inFile -> $outFile (256 bytes)")
  }
}
