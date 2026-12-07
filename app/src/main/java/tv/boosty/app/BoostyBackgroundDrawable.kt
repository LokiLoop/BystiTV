package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Quiet, TV-friendly vector artwork. The final accent wash keeps every scene
 * inside the currently selected Boosty color theme.
 */
class BoostyBackgroundDrawable(
    private val context: Context,
    private val scene: String,
    private val accent: Int,
 ) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val overlayStyle = SettingsRepository(context).backgroundOverlay() ?: "dark"

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        val save = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 1920f, bounds.height() / 1080f)

        // Flat BYSTI canvas: scenes stay as an almost invisible texture while
        // the app itself paints its own surfaces on top.
        paint.shader = LinearGradient(
            0f, 0f, 0f, 1080f,
            Color.rgb(16, 16, 20), Color.rgb(8, 8, 10), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)
        paint.shader = null

        when (scene) {
            "alps" -> drawAlps(canvas)
            "aurora" -> drawAurora(canvas)
            "vyborg" -> drawVyborg(canvas)
            "saint_petersburg" -> drawSaintPetersburg(canvas)
            "moscow" -> drawMoscow(canvas)
            "murino" -> drawMurino(canvas)
            "dartagnan" -> drawDArtagnan(canvas)
            "cats" -> drawCats(canvas)
            else -> drawStandard(canvas)
        }

        canvas.drawColor(Color.argb(226, 6, 6, 8))

        // The selected overlay changes only the background; button accent colors stay independent.
        when (overlayStyle) {
            "light" -> canvas.drawColor(Color.argb(82, 255, 255, 255))
            "transparent" -> Unit
            "pantone_very_peri" -> canvas.drawColor(Color.argb(78, 102, 103, 171))
            "pantone_peach_fuzz" -> canvas.drawColor(Color.argb(76, 255, 190, 152))
            "pantone_classic_blue" -> canvas.drawColor(Color.argb(82, 15, 76, 129))
            "pantone_amazon" -> canvas.drawColor(Color.argb(82, 59, 122, 87))
            "pantone_chili_pepper" -> canvas.drawColor(Color.argb(78, 155, 27, 48))
            else -> canvas.drawColor(Color.argb(105, 0, 0, 0))
        }
        canvas.restoreToCount(save)
    }

    private fun drawStandard(canvas: Canvas) {
        paint.shader = LinearGradient(0f, 0f, 1920f, 1080f,
            Color.rgb(17, 22, 32), Color.rgb(8, 11, 18), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)
        paint.shader = null
    }

    private fun drawAlps(canvas: Canvas) {
        paint.shader = LinearGradient(0f, 0f, 0f, 1080f,
            Color.rgb(31, 52, 76), Color.rgb(12, 20, 31), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)
        paint.shader = null
        paint.color = Color.rgb(210, 202, 177)
        canvas.drawCircle(1510f, 235f, 76f, paint)
        polygon(canvas, intArrayOf(0, 770, 260, 420, 440, 610, 690, 300, 910, 650, 1120, 385, 1400, 720, 1640, 460, 1920, 740, 1920, 1080, 0, 1080), Color.rgb(72, 94, 111))
        polygon(canvas, intArrayOf(0, 850, 270, 590, 470, 760, 690, 390, 850, 600, 1070, 470, 1320, 790, 1540, 560, 1780, 760, 1920, 650, 1920, 1080, 0, 1080), Color.rgb(43, 66, 82))
        polygon(canvas, intArrayOf(475, 650, 690, 390, 770, 505, 710, 470, 690, 520, 650, 475, 610, 560), Color.rgb(190, 196, 192))
        polygon(canvas, intArrayOf(1050, 560, 1120, 385, 1195, 490, 1138, 455, 1110, 500), Color.rgb(205, 207, 197))
        polygon(canvas, intArrayOf(0, 890, 340, 760, 640, 850, 960, 700, 1290, 870, 1600, 730, 1920, 860, 1920, 1080, 0, 1080), Color.rgb(24, 43, 52))
    }

    private fun drawAurora(canvas: Canvas) {
        paint.shader = LinearGradient(0f, 0f, 0f, 1080f,
            Color.rgb(13, 29, 53), Color.rgb(8, 17, 30), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)
        paint.shader = null
        for (i in 0 until 34) {
            paint.color = Color.argb(90 + (i % 3) * 25, 210, 225, 220)
            val x = ((i * 173) % 1880 + 20).toFloat()
            val y = ((i * 97) % 440 + 35).toFloat()
            canvas.drawCircle(x, y, if (i % 5 == 0) 2.6f else 1.4f, paint)
        }
        auroraRibbon(canvas, 470f, 290f, 680f, 70f, Color.rgb(52, 160, 139), 76f)
        auroraRibbon(canvas, 720f, 430f, 860f, 40f, Color.rgb(77, 139, 173), 54f)
        auroraRibbon(canvas, 1110f, 360f, 610f, 30f, Color.rgb(109, 155, 130), 42f)
        polygon(canvas, intArrayOf(0, 790, 250, 710, 510, 770, 780, 690, 1050, 780, 1350, 690, 1640, 760, 1920, 680, 1920, 1080, 0, 1080), Color.rgb(19, 39, 48))
        polygon(canvas, intArrayOf(0, 900, 330, 820, 690, 900, 1040, 810, 1400, 900, 1710, 820, 1920, 880, 1920, 1080, 0, 1080), Color.rgb(12, 26, 35))
    }

    private fun auroraRibbon(canvas: Canvas, startX: Float, startY: Float, width: Float, height: Float, color: Int, stroke: Float) {
        val path = Path().apply {
            moveTo(startX, startY)
            cubicTo(startX + width * .25f, startY - height, startX + width * .62f, startY + height * .55f, startX + width, startY - height * .25f)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.argb(38, Color.red(color), Color.green(color), Color.blue(color))
        canvas.drawPath(path, paint)
        paint.strokeWidth = stroke * .34f
        paint.color = Color.argb(85, Color.red(color), Color.green(color), Color.blue(color))
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawVyborg(canvas: Canvas) {
        paint.shader = LinearGradient(0f, 0f, 0f, 1080f,
            Color.rgb(36, 52, 70), Color.rgb(13, 24, 35), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)
        paint.shader = null
        paint.color = Color.argb(105, 226, 194, 133)
        canvas.drawCircle(1490f, 220f, 54f, paint)

        // Distant old-town roofs and the recognizable silhouette of the castle tower.
        polygon(canvas, intArrayOf(0, 650, 160, 570, 310, 640, 480, 530, 660, 650, 840, 560, 1010, 650, 1220, 520, 1430, 650, 1620, 555, 1920, 650, 1920, 1080, 0, 1080), Color.rgb(44, 61, 72))
        rect(canvas, 1170f, 340f, 1295f, 780f, Color.rgb(75, 84, 85))
        polygon(canvas, intArrayOf(1150, 345, 1232, 235, 1315, 345), Color.rgb(91, 91, 82))
        rect(canvas, 1208f, 275f, 1257f, 355f, Color.rgb(102, 105, 98))
        rect(canvas, 1222f, 405f, 1243f, 480f, Color.rgb(20, 31, 40))
        polygon(canvas, intArrayOf(0, 760, 130, 650, 270, 760, 410, 680, 550, 760, 720, 650, 900, 770, 1080, 660, 1260, 760, 1450, 670, 1630, 760, 1800, 650, 1920, 740, 1920, 1080, 0, 1080), Color.rgb(30, 46, 57))

        // Foreground historic buildings with subdued warm roofs.
        building(canvas, 130f, 720f, 310f, 1010f, Color.rgb(79, 87, 88), Color.rgb(111, 76, 62))
        building(canvas, 470f, 790f, 680f, 1040f, Color.rgb(65, 79, 84), Color.rgb(105, 72, 62))
        building(canvas, 1450f, 735f, 1690f, 1030f, Color.rgb(72, 83, 84), Color.rgb(115, 79, 63))
        building(canvas, 1710f, 800f, 1900f, 1040f, Color.rgb(60, 76, 82), Color.rgb(103, 70, 59))
        rect(canvas, 0f, 1030f, 1920f, 1080f, Color.rgb(15, 37, 48))
        paint.color = Color.argb(50, 176, 196, 190)
        canvas.drawRect(0f, 1042f, 1920f, 1045f, paint)
    }

    private fun drawSaintPetersburg(canvas: Canvas) {
        paint.shader = LinearGradient(0f, 0f, 0f, 1080f, Color.rgb(38, 57, 77), Color.rgb(12, 24, 38), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint); paint.shader = null
        // Neva river and the distant classical embankment.
        rect(canvas, 0f, 790f, 1920f, 1080f, Color.rgb(24, 53, 68))
        polygon(canvas, intArrayOf(0,690,180,620,360,680,560,600,760,680,960,610,1180,680,1400,600,1620,680,1820,610,1920,650,1920,850,0,850), Color.rgb(66,78,82))
        // Peter and Paul Cathedral spire.
        rect(canvas, 430f, 455f, 560f, 795f, Color.rgb(112,111,99))
        polygon(canvas, intArrayOf(420,460,495,360,570,460), Color.rgb(139,119,87))
        polygon(canvas, intArrayOf(470,360,495,105,520,360), Color.rgb(190,164,111))
        rect(canvas, 489f, 250f, 501f, 320f, Color.rgb(204,181,130))
        // Winter Palace silhouette and columns.
        rect(canvas, 790f, 575f, 1500f, 800f, Color.rgb(115,105,85))
        polygon(canvas, intArrayOf(770,580,1145,485,1520,580), Color.rgb(142,119,87))
        for (x in 830..1450 step 62) rect(canvas, x.toFloat(), 620f, x+18f, 790f, Color.rgb(158,145,116))
        // Palace bridge spans the river.
        rect(canvas, 0f, 855f, 1920f, 870f, Color.rgb(91,100,99))
        for (x in 120..1800 step 340) {
            rect(canvas, x.toFloat(), 820f, x+180f, 845f, Color.rgb(105,111,104))
            rect(canvas, x+15f, 790f, x+30f, 855f, Color.rgb(125,121,103))
        }
        for (x in 80..1800 step 220) rect(canvas, x.toFloat(), 930f, x+110f, 933f, Color.argb(70,180,198,205))
    }

    private fun drawMoscow(canvas: Canvas) {
        paint.shader = LinearGradient(0f, 0f, 0f, 1080f, Color.rgb(42,52,69), Color.rgb(15,22,33), Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,1920f,1080f,paint); paint.shader = null
        rect(canvas,0f,800f,1920f,1080f,Color.rgb(28,37,43))
        // Kremlin wall and towers.
        rect(canvas,180f,570f,1740f,850f,Color.rgb(105,82,69))
        polygon(canvas,intArrayOf(150,575,260,490,370,575),Color.rgb(139,94,67))
        polygon(canvas,intArrayOf(650,575,760,475,870,575),Color.rgb(139,94,67))
        polygon(canvas,intArrayOf(1280,575,1390,475,1500,575),Color.rgb(139,94,67))
        for (x in 230..1680 step 80) rect(canvas,x.toFloat(),620f,x+22f,670f,Color.rgb(35,43,48))
        // Spasskaya-style clock tower.
        rect(canvas,875f,355f,1050f,815f,Color.rgb(128,91,70))
        polygon(canvas,intArrayOf(850,360,962,245,1075,360),Color.rgb(151,111,76))
        polygon(canvas,intArrayOf(935,245,962,105,989,245),Color.rgb(179,150,104))
        paint.color = Color.rgb(190,174,134); canvas.drawCircle(962f,445f,43f,paint)
        paint.color = Color.rgb(54,57,56); canvas.drawCircle(962f,445f,34f,paint)
        // St Basil's domes.
        val domes = listOf(430f to 560f, 520f to 520f, 610f to 565f, 700f to 535f)
        domes.forEachIndexed { i, p ->
            rect(canvas,p.first-28f,650f,p.first+28f,790f,Color.rgb(147,116,82))
            paint.color = listOf(Color.rgb(145,105,77),Color.rgb(119,130,111),Color.rgb(161,133,92),Color.rgb(117,105,91))[i]
            canvas.drawOval(p.first-37f,p.second-50f,p.first+37f,p.second+30f,paint)
            polygon(canvas,intArrayOf((p.first-30).toInt(),(p.second-42).toInt(),p.first.toInt(),(p.second-105).toInt(),(p.first+30).toInt(),(p.second-42).toInt()),Color.rgb(169,143,101))
        }
    }

    private fun drawMurino(canvas: Canvas) {
        paint.shader = LinearGradient(0f,0f,0f,1080f,Color.rgb(58,58,64),Color.rgb(20,24,31),Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,1920f,1080f,paint); paint.shader=null
        // Dense new-build skyline and a deliberately chaotic parking lot.
        for (i in 0..5) {
            val x = 80f + i*310f
            rect(canvas,x,300f+(i%2)*80f,x+250f,850f,Color.rgb(72+i*2,78+i*2,84+i*2))
            for (row in 0..7) for (col in 0..3) rect(canvas,x+24+col*52f,340f+(i%2)*80f+row*55f,x+48+col*52f,370f+(i%2)*80f+row*55f,Color.argb(95,190,174,135))
        }
        rect(canvas,0f,850f,1920f,1080f,Color.rgb(30,33,36))
        fun wreck(x:Float,y:Float,s:Float,body:Int,tilt:Float) {
            val save=canvas.save(); canvas.rotate(tilt,x,y)
            rect(canvas,x-105*s,y-35*s,x+105*s,y+22*s,body)
            polygon(canvas,intArrayOf((x-65*s).toInt(),(y-35*s).toInt(),(x-35*s).toInt(),(y-78*s).toInt(),(x+42*s).toInt(),(y-78*s).toInt(),(x+78*s).toInt(),(y-35*s).toInt()),Color.rgb(49,57,62))
            rect(canvas,x-45*s,y-67*s,x+30*s,y-43*s,Color.rgb(91,111,119))
            paint.color=Color.rgb(12,14,17); canvas.drawCircle(x-62*s,y+24*s,24*s,paint); canvas.drawCircle(x+62*s,y+24*s,24*s,paint)
            rect(canvas,x-100*s,y-18*s,x-70*s,y-9*s,Color.rgb(115,106,88))
            canvas.restoreToCount(save)
        }
        wreck(360f,945f,1.15f,Color.rgb(103,74,64),-9f)
        wreck(820f,1000f,1.35f,Color.rgb(73,83,88),7f)
        wreck(1370f,930f,1.05f,Color.rgb(111,99,70),-5f)
        paint.color=Color.rgb(165,151,119)
        canvas.drawLine(570f,890f,610f,865f,paint); canvas.drawLine(610f,865f,642f,892f,paint)
    }

    private fun drawDArtagnan(canvas: Canvas) {
        paint.shader=LinearGradient(0f,0f,0f,1080f,Color.rgb(53,48,59),Color.rgb(18,21,30),Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,1920f,1080f,paint); paint.shader=null
        // Moonlit stone courtyard.
        rect(canvas,0f,790f,1920f,1080f,Color.rgb(42,42,47))
        for (x in 0..1920 step 180) rect(canvas,x.toFloat(),790f,x+2f,1080f,Color.argb(40,190,174,145))
        rect(canvas,210f,330f,430f,800f,Color.rgb(65,61,61))
        polygon(canvas,intArrayOf(180,335,320,220,460,335),Color.rgb(88,72,65))
        // Musketeer silhouette, hat, feather, coat and boots.
        paint.color=Color.rgb(153,126,92); canvas.drawCircle(970f,350f,62f,paint)
        rect(canvas,905f,265f,1035f,286f,Color.rgb(43,39,39))
        polygon(canvas,intArrayOf(905,265,940,205,1020,205,1050,265),Color.rgb(53,47,45))
        val feather=Path().apply{moveTo(1005f,220f);cubicTo(1080f,145f,1095f,220f,1030f,260f)}
        paint.style=Paint.Style.STROKE; paint.strokeWidth=13f; paint.color=Color.rgb(151,126,99); canvas.drawPath(feather,paint); paint.style=Paint.Style.FILL
        polygon(canvas,intArrayOf(900,430,1040,430,1115,710,1050,780,870,780,825,700),Color.rgb(75,66,62))
        rect(canvas,900f,740f,950f,930f,Color.rgb(36,35,37)); rect(canvas,1010f,740f,1060f,930f,Color.rgb(36,35,37))
        rect(canvas,860f,915f,960f,950f,Color.rgb(24,25,28)); rect(canvas,1015f,915f,1110f,950f,Color.rgb(24,25,28))
        // Arm and long rapier angled toward the right.
        paint.color=Color.rgb(151,126,92); canvas.drawLine(1030f,485f,1195f,565f,paint)
        paint.strokeWidth=9f; paint.color=Color.rgb(186,190,190); canvas.drawLine(1195f,565f,1510f,285f,paint)
        paint.strokeWidth=17f; paint.color=Color.rgb(133,111,82); canvas.drawLine(1175f,545f,1210f,580f,paint)
        paint.strokeWidth=6f; paint.color=Color.rgb(191,168,122); canvas.drawLine(1160f,535f,1230f,590f,paint)
        paint.strokeWidth=1f
    }

    private fun drawCats(canvas: Canvas) {
        paint.shader=LinearGradient(0f,0f,0f,1080f,Color.rgb(48,54,69),Color.rgb(16,22,32),Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,1920f,1080f,paint); paint.shader=null
        // Soft moonlit interior with two friendly cats: ginger and black.
        rect(canvas,0f,820f,1920f,1080f,Color.rgb(32,39,48))
        fun cat(cx:Float,cy:Float,scale:Float,fur:Int,eye:Int) {
            paint.color=fur
            canvas.drawOval(cx-175*scale,cy-5*scale,cx+175*scale,cy+250*scale,paint)
            canvas.drawCircle(cx,cy,125*scale,paint)
            val ears=Path().apply{
                moveTo(cx-105*scale,cy-55*scale); lineTo(cx-125*scale,cy-180*scale); lineTo(cx-25*scale,cy-112*scale); close()
                moveTo(cx+105*scale,cy-55*scale); lineTo(cx+125*scale,cy-180*scale); lineTo(cx+25*scale,cy-112*scale); close()
            }; canvas.drawPath(ears,paint)
            paint.color=Color.rgb(210,155,145)
            canvas.drawCircle(cx-75*scale,cy-30*scale,17*scale,paint); canvas.drawCircle(cx+75*scale,cy-30*scale,17*scale,paint)
            paint.color=eye
            canvas.drawOval(cx-62*scale,cy-5*scale,cx-25*scale,cy+35*scale,paint)
            canvas.drawOval(cx+25*scale,cy-5*scale,cx+62*scale,cy+35*scale,paint)
            paint.color=Color.rgb(225,190,174); canvas.drawCircle(cx,cy+58*scale,13*scale,paint)
            paint.color=fur
            val tail=Path().apply{moveTo(cx+130*scale,cy+180*scale);cubicTo(cx+250*scale,cy+240*scale,cx+260*scale,cy+80*scale,cx+210*scale,cy+85*scale)}
            paint.style=Paint.Style.STROKE; paint.strokeWidth=28*scale; paint.strokeCap=Paint.Cap.ROUND; canvas.drawPath(tail,paint); paint.style=Paint.Style.FILL
        }
        cat(650f,590f,1.05f,Color.rgb(181,104,48),Color.rgb(175,197,103))
        cat(1260f,590f,1.05f,Color.rgb(25,27,31),Color.rgb(177,198,119))
    }

    private fun building(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, wall: Int, roof: Int) {
        rect(canvas, left, top + 58f, right, bottom, wall)
        val roofPath = Path().apply {
            moveTo(left - 18f, top + 62f)
            lineTo((left + right) / 2f, top)
            lineTo(right + 18f, top + 62f)
            close()
        }
        paint.color = roof
        canvas.drawPath(roofPath, paint)
        paint.color = Color.argb(105, 218, 197, 166)
        val windowW = 20f
        var x = left + 28f
        while (x < right - 12f) {
            rect(canvas, x, top + 100f, x + windowW, top + 142f, Color.argb(115, 222, 183, 124))
            rect(canvas, x, top + 180f, x + windowW, top + 222f, Color.argb(85, 222, 183, 124))
            x += 55f
        }
    }

    private fun polygon(canvas: Canvas, points: IntArray, color: Int) {
        val path = Path()
        path.moveTo(points[0].toFloat(), points[1].toFloat())
        var i = 2
        while (i < points.size) {
            path.lineTo(points[i].toFloat(), points[i + 1].toFloat())
            i += 2
        }
        path.close()
        paint.color = color
        paint.shader = null
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
    }

    private fun rect(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        paint.color = color
        paint.shader = null
        paint.style = Paint.Style.FILL
        canvas.drawRect(left, top, right, bottom, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
