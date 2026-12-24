package dev.pi.hub

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * 分享卡（A-2 保留说明）：**卡片位图与外框预览有意固定深色品牌样式**（scrim 黑 45%、面板 0xFF101116、
 * 拖柄 0xFF4A4B55、按钮字 0xFFF2F3F6、主按钮 0xFF4D6CFF），不跟 `LocalPiColors` 浅色主题走。
 * 理由：分享图是导出到聊天软件/相册的「产品卡片」，两端（web 导出图 / 安卓）逐像素对齐，
 * 与宿主 app 当前主题无关；预览的深色底只是让位图边缘与卡片背景一致（避免白边）。
 * 所以这里的硬编码色值不是遗漏，后续 lane 不要改成主题 token。
 */

private fun parseHexColor(hex: String, fallback: Int): Int =
    runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

private fun buildShareCardTextLayout(
    text: String,
    paint: TextPaint,
    widthPx: Int,
    lineHeightPx: Float,
): StaticLayout {
    val extra = (lineHeightPx - paint.fontSpacing).coerceAtLeast(0f)
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(1))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setIncludePad(false)
        .setLineSpacing(extra, 1f)
        .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        .build()
}

/**
 * 按统一排版规范绘制分享摘录卡片位图（纯 Canvas/StaticLayout，不依赖 Compose 布局测量）。
 * 画面结构：深色圆角卡 → 品牌（π pi-hub）→ 背景大引号 → 摘录正文 → 分隔线 → 摘录日期 → AI 声明。
 */
internal fun renderShareCardBitmap(
    context: Context,
    model: ShareCardModel,
    dateLabel: String,
    disclaimer: String,
    layout: ShareCardLayout = shareCardLayout(),
): Bitmap {
    val scale = layout.scale.toFloat()
    val outerPad = layout.outerPadding * scale
    val pad = layout.padding * scale
    val cardW = layout.width * scale
    val contentW = cardW - pad * 2f
    val bg = parseHexColor(layout.background, Color.BLACK)
    val cardBg = parseHexColor(layout.cardBackground, 0xFF1C1D23.toInt())
    val fg = parseHexColor(layout.fg, Color.WHITE)
    val fgDim = parseHexColor(layout.fgDim, Color.GRAY)
    val accent = parseHexColor(layout.accent, 0xFF4D6CFF.toInt())

    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fg
        textSize = layout.bodyFontSize * scale
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    val bodyLayout = buildShareCardTextLayout(
        text = model.text,
        paint = bodyPaint,
        widthPx = contentW.toInt(),
        lineHeightPx = layout.bodyLineHeight * scale,
    )
    val logoH = layout.logoHeight * scale
    val gap = layout.sectionGap * scale
    val dividerGap = layout.dividerGap * scale
    val dividerH = scale
    val dateH = layout.dateFontSize * scale * 1.35f
    val disclaimerH = layout.disclaimerFontSize * scale * 1.35f
    val cardH = pad + logoH + gap + bodyLayout.height + dividerGap + dividerH + dividerGap + dateH + disclaimerH + pad
    val bitmapW = (cardW + outerPad * 2f).toInt().coerceAtLeast(1)
    val bitmapH = (cardH + outerPad * 2f).toInt().coerceAtLeast(1)

    val bitmap = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(bg)

    val cardRect = RectF(outerPad, outerPad, outerPad + cardW, outerPad + cardH)
    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
    canvas.drawRoundRect(cardRect, layout.radius * scale, layout.radius * scale, cardPaint)

    // 背景大引号（低透明度，居右上，不压正文可读性）
    val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fg
        alpha = 32
        textSize = layout.quoteSize * scale
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    canvas.drawText("”", outerPad + cardW - pad - quotePaint.measureText("”"), outerPad + pad + layout.quoteSize * scale * 0.82f, quotePaint)

    // 品牌：小圆角方块 π + 文本
    val logoLeft = outerPad + pad
    val logoTop = outerPad + pad
    val logoBox = logoH
    val logoBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    canvas.drawRoundRect(RectF(logoLeft, logoTop, logoLeft + logoBox, logoTop + logoBox), logoBox * 0.28f, logoBox * 0.28f, logoBg)
    val logoGlyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = logoBox * 0.74f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val glyphBaseline = logoTop + logoBox * 0.5f - (logoGlyph.descent() + logoGlyph.ascent()) / 2f
    canvas.drawText("π", logoLeft + logoBox * 0.5f, glyphBaseline, logoGlyph)
    val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        textSize = logoH * 0.88f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val brandBaseline = logoTop + logoBox * 0.5f - (brandPaint.descent() + brandPaint.ascent()) / 2f
    canvas.drawText(layout.brand, logoLeft + logoBox + 8f * scale, brandBaseline, brandPaint)

    // 正文
    val bodyTop = logoTop + logoBox + gap
    canvas.save()
    canvas.translate(logoLeft, bodyTop)
    bodyLayout.draw(canvas)
    canvas.restore()

    // 分隔线
    val dividerY = bodyTop + bodyLayout.height + dividerGap
    val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fg
        alpha = 26
        strokeWidth = dividerH
    }
    canvas.drawLine(logoLeft, dividerY, logoLeft + contentW, dividerY, dividerPaint)

    // 摘录日期 + 声明
    val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fg
        textSize = layout.dateFontSize * scale
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    val dateBaseline = dividerY + dividerGap + datePaint.textSize
    canvas.drawText(dateLabel, logoLeft, dateBaseline, datePaint)
    val disclaimerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fgDim
        textSize = layout.disclaimerFontSize * scale
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    canvas.drawText(disclaimer, logoLeft, dateBaseline + dateH, disclaimerPaint)

    return bitmap
}

/** 当前本地日期 `yyyy-MM-dd`（与网页 `shareCardDate` 同形）。 */
internal fun shareCardDateText(now: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

/** PNG 写盘到 cacheDir/share（FileProvider 可分享；返回文件）。 */
internal fun writeShareCardPng(cacheDir: File, bitmap: Bitmap, now: Long = System.currentTimeMillis()): File {
    val dir = File(cacheDir, "share").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
    val file = File(dir, "pi-hub-share-$stamp.png")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    return file
}

/** 分享 PNG 图片（ACTION_SEND + FileProvider URI，MIME image/png）。 */
fun shareShareCardPng(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, Strings.t("shareCard.title")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        Toast.makeText(context, Strings.t("shareCard.shareFailed", "message" to (it.message ?: "")), Toast.LENGTH_SHORT).show()
    }
}

/** 保存 PNG 到相册（API 29+ MediaStore；26–28 落应用图片目录），返回是否成功。 */
internal fun saveShareCardPng(context: Context, bitmap: Bitmap, now: Long = System.currentTimeMillis()): Boolean {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
    val name = "pi-hub-share-$stamp.png"
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/pi-hub")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return@runCatching false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.cacheDir, "pi-hub").apply { mkdirs() }
            val file = File(dir, name)
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            true
        }
    }.getOrDefault(false)
}

/**
 * 分享摘录图片预览：底部弹层（卡片位图预览 + 分享 / 保存图片），对齐官方分享页结构。
 *
 * 保留手写 Dialog（未改用 PiDialog/ModalBottomSheet）：它是自绘 scrim + 圆角底部面板 + 深色品牌样式，
 * 且 check-ui #15 锁全场 `ModalBottomSheet(` ≤ 1（排队面板独占）、#140 锚定 `ShareCardDialog(text = text`；
 * 只有 inset 收进 `Insets.kt`（`navigationBarInset()`）。
 */
@Composable
internal fun ShareCardDialog(text: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val model = remember(text) { shareCardModel(text, shareCardDateText()) } ?: return
    val dateLabel = remember(model) { Strings.t("shareCard.excerptDate", "date" to model.date) }
    val disclaimer = remember { Strings.t("shareCard.disclaimer") }
    val layout = remember { shareCardLayout() }
    // 分享摘录卡片（B-37）：同一模型/排版规范生成位图预览。
    val bitmap = remember(model) {
        renderShareCardBitmap(context, model, dateLabel, disclaimer, layout)
    }
    DisposableEffect(bitmap) {
        onDispose { bitmap.recycle() }
    }
    val maxPreviewHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(ComposeColor.Black.copy(alpha = 0.45f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = {}),
                color = ComposeColor(0xFF101116),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarInset()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.12f)
                            .height(4.dp)
                            .background(ComposeColor(0xFF4A4B55), RoundedCornerShape(2.dp)),
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxPreviewHeight)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = Strings.t("shareCard.title"),
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat()),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val file = writeShareCardPng(context.cacheDir, bitmap)
                                    shareShareCardPng(context, file)
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        Strings.t("shareCard.shareFailed", "message" to (err.message ?: "")),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                        ) {
                            Text(Strings.t("shareCard.share"), color = ComposeColor(0xFFF2F3F6), fontSize = 15.sp)
                        }
                        Button(
                            onClick = {
                                val ok = saveShareCardPng(context, bitmap)
                                Toast.makeText(
                                    context,
                                    if (ok) Strings.t("shareCard.saved") else Strings.t("shareCard.saveFailed", "message" to ""),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ComposeColor(0xFF4D6CFF)),
                        ) {
                            Text(Strings.t("shareCard.saveImage"), color = ComposeColor.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}
