package io.github.mangi.eta.agent.poker

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random

/**
 * 拿留下来的牌桌画面离线重认一遍，用来核对改动前后认得一不一样，或者量耗时。
 * read <倍率> <图…>：一张一行结果；bench <倍率> <图…>：认牌、算胜率各要多久、占多少内存。
 * 设了环境变量 JPG=0.92 就先压一遍，和手机上传过来的画面一样。
 */
fun main(args: Array<String>) {
    val scale = args[1].toFloat()
    val desk = TableFrame.Desk()
    val quality = System.getenv("JPG")?.toFloat()
    fun load(path: String): TableFrame {
        val picture = ImageIO.read(File(path)).let { if (quality == null) it else squeeze(it, quality) }
        return TableFrame(picture.width, picture.height, scale, picture.getRGB(0, 0, picture.width, picture.height, null, 0, picture.width), desk)
    }
    val paths = args.drop(2)
    if (args[0] == "read") for (path in paths) {
        val frame = load(path)
        val t = PokerTableReader.read(frame)
        println("${File(path).name}\t${t.hole.joinToString(" ")}\t${t.board.joinToString(" ")}\tunsure=${t.boardUnsure}\tturn=${t.myTurn}\tcall=${t.toCall}" +
            "\traise=${t.raiseTo}\tpot=${t.pot}\tstack=${t.stack}\topponents=${t.opponents}\tnext=${t.nextHand}\tfold=${t.fold}" +
            "\tlobby=${PokerLobby.next(frame)?.let { "${it.box} ${it.newGame}" }}\tagain=${PokerLobby.finished(frame)}")
        if (System.getenv("BUTTONS") != null) PokerLobby.buttons(frame).forEach { println("  $it") }
    } else {
        val frames = paths.map(::load)
        val (turns, waits) = frames.partition { PokerTableReader.read(it).myTurn }
        println("画面 ${frames.size} 张，轮到自己 ${turns.size} 张")
        if (turns.isNotEmpty()) measure("认牌，轮到自己") { PokerTableReader.read(turns[it % turns.size]) }
        if (waits.isNotEmpty()) measure("认牌，没轮到") { PokerTableReader.read(waits[it % waits.size]) }
        if (waits.isNotEmpty()) measure("找「再来一局」") { PokerLobby.finished(waits[it % waits.size]) }
        for (rivals in listOf(1, 3, 9)) measure("算胜率，$rivals 个对手") { PokerOdds.winRate(Card.parse("As Td"), emptyList(), rivals, 0.45f, random = Random(it)) }
    }
}

private fun measure(label: String, times: Int = 200, block: (Int) -> Any?) {
    val threads = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    repeat(times) { block(it) }
    val before = threads.currentThreadAllocatedBytes
    val ms = DoubleArray(times) { val began = System.nanoTime(); block(it); (System.nanoTime() - began) / 1e6 }
    val each = (threads.currentThreadAllocatedBytes - before) / times / 1024
    ms.sort()
    println("%s：一半在 %.1f 毫秒内，九成在 %.1f 毫秒内，每次占内存 %d KB".format(label, ms[times / 2], ms[times * 9 / 10], each))
}

private fun squeeze(picture: BufferedImage, quality: Float): BufferedImage {
    val plain = BufferedImage(picture.width, picture.height, BufferedImage.TYPE_INT_RGB)
    plain.createGraphics().drawImage(picture, 0, 0, null)
    val bytes = ByteArrayOutputStream()
    val writer = ImageIO.getImageWritersByFormatName("jpg").next()
    writer.output = ImageIO.createImageOutputStream(bytes)
    writer.write(null, IIOImage(plain, null, null), writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality })
    writer.dispose()
    return ImageIO.read(ByteArrayInputStream(bytes.toByteArray()))
}
