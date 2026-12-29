package io.github.mangi.eta.agent.poker

import java.awt.Rectangle
import java.awt.Robot
import java.awt.event.InputEvent
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

private fun squeeze(shot: BufferedImage): BufferedImage {
    val writer = ImageIO.getImageWritersByFormatName("jpg").next()
    val how = writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = 0.92f }
    val out = ByteArrayOutputStream()
    ImageIO.createImageOutputStream(out).use { writer.output = it; writer.write(null, IIOImage(shot, null, null), how) }
    writer.dispose()
    return ImageIO.read(ByteArrayInputStream(out.toByteArray()))
}

/** 云端牌局台：用 PANG 里同一份认牌和打牌代码，和 PokerTH 自带的电脑对手打，记下每一步。 */
fun main(args: Array<String>) {
    val (out, width, height, scale, seconds) = args
    // TRAINED 是 App 里用的打法；其余是旧规则的档位，留着对照。
    val style = PokerStyle.entries.firstOrNull { it.name == args[5] }
    val robot = Robot()
    val area = Rectangle(width.toInt(), height.toInt())
    val began = System.nanoTime()
    fun clock() = (System.nanoTime() - began) / 1_000_000
    var last: IntArray? = null
    var saved = 0
    var dark = 0
    var whole = 0
    var image: BufferedImage? = null
    fun save(name: String) { image?.let { ImageIO.write(it, "png", File(out, "$name.png")) } }
    var lookedAt = -6_000L
    var score = PokerScore()
    val screen = object : PokerScreen {
        override fun look(fold: TableBox?): TableFrame? {
            val shot = robot.createScreenCapture(area)
            val pixels = (shot.raster.dataBuffer as DataBufferInt).data
            // 和引擎一样：弃牌按钮没亮就不给整张图。
            fold?.let(PokerTableReader::lamp)?.let { if (shot.getRGB(it.x, it.y) shr 16 and 255 < it.red) { dark++; return null } }
            whole++
            if (last?.contentEquals(pixels) == true) return null
            last = pixels
            image = shot
            // 每隔几秒留一张，看菜单、弹窗和对手出牌的样子。
            if (clock() - lookedAt > 6_000 && saved < 60) { lookedAt = clock(); save("s%03d-%06d".format(++saved, clock())) }
            // 手机上画面从引擎传过来要压一遍，这里照样压。
            val squeezed = squeeze(shot)
            return TableFrame(shot.width, shot.height, scale.toFloat(), squeezed.getRGB(0, 0, shot.width, shot.height, null, 0, shot.width))
        }
        override fun tap(x: Int, y: Int) {
            robot.mouseMove(x, y); Thread.sleep(15)
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(30); robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
            println("${clock()} tap $x $y")
            if (score.decisions == 0 && saved < 60) save("s%03d-%06d-tap".format(++saved, clock()))
        }
        override fun offline() = true
    }
    val table = File(out, "decisions.tsv").printWriter()
    table.println("ms\tn\thole\tboard\tunsure\tpot\tcall\traiseTo\tstack\topp\tmove\twin\tneeded\traiseBy\tlook\tread\tthink\ttap")
    var count = 0
    val player = PokerPlayer(screen, plan = { spot, random, games -> if (style == null) PokerPolicy.decide(spot, random, games) else PokerBrain.decide(spot, style, random, games) }, onScore = { now ->
        if (now.decisions != score.decisions) now.last?.let { s ->
            if (++count <= 90) save("d%03d".format(count))
            val t = s.table
            table.println(listOf(clock(), count, t.hole.joinToString(" "), t.board.joinToString(" "), t.boardUnsure, t.pot, t.toCall, t.raiseTo, t.stack, t.opponents,
                s.decision.move, "%.3f".format(s.decision.winRate), "%.3f".format(s.decision.needed), s.decision.raiseBy,
                s.lookMs, s.readMs, s.thinkMs, s.tapMs).joinToString("\t"))
            table.flush()
        }
        if (now.games != score.games || now.hands != score.hands) println("${clock()} games=${now.games} hands=${now.hands} stack=${now.stack}")
        score = now
    })
    try { runBlocking { withTimeoutOrNull(seconds.toLong() * 1000) { player.play() } } }
    catch (stopped: PokerStopped) { println("stopped ${stopped.message}") }
    save("end")
    println("games=${score.games} hands=${score.hands} decisions=${score.decisions} average=${score.averageMs}ms slowest=${score.slowestMs}ms whole=$whole dark=$dark")
    System.exit(0)
}
