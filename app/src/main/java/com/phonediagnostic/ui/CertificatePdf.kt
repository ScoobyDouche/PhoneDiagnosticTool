package com.phonediagnostic.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.phonediagnostic.R
import com.phonediagnostic.data.CheckStatus
import com.phonediagnostic.data.CheckupTest
import com.phonediagnostic.data.HealthFactor
import com.phonediagnostic.data.cert.CertificatePayload
import com.phonediagnostic.data.cert.VerificationCheck
import com.phonediagnostic.data.cert.VerificationResult
import com.phonediagnostic.data.cert.Verdict
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Draws a one-page A4 checkup certificate with the platform's PdfDocument, so
 * no PDF library ships in the app. Text comes from string resources, so the
 * page is in the seller's language; the signed .pdcert file next to it is
 * language-neutral and is what a buyer actually verifies.
 */
object CertificatePdf {

    private const val W = 595 // A4 at 72 dpi
    private const val H = 842
    private const val M = 40f

    private const val INK = 0xFF1C2427.toInt()
    private const val MUTED = 0xFF5B6770.toInt()
    private const val BAND = 0xFF1F4E5A.toInt()
    private const val RULE = 0xFFD5DADD.toInt()
    private const val GOOD = 0xFF2E7D32.toInt()
    private const val FAIR = 0xFFB26A00.toInt()
    private const val POOR = 0xFFC62828.toInt()

    fun render(
        context: Context,
        payload: CertificatePayload,
        code: String?,
        selfCheck: VerificationResult?,
        logo: Bitmap?,
        /** A shop re-issuing someone else's certificate under its own name; the signed contents are unchanged. */
        brandName: String? = null,
        brandContact: String? = null
    ): ByteArray {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
        val shown = if (payload.shopName == null && brandName != null) {
            payload.copy(shopName = brandName, shopContact = brandContact)
        } else payload
        Drawer(context, page.canvas).draw(shown, code, selfCheck, logo)
        doc.finishPage(page)
        return ByteArrayOutputStream().use { out ->
            doc.writeTo(out)
            doc.close()
            out.toByteArray()
        }
    }

    private class Drawer(private val ctx: Context, private val c: Canvas) {
        private var y = 0f

        private fun paint(size: Float, color: Int = INK, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        /** Wrapped text at (x, y) in [width]; returns its height. */
        private fun text(s: String, x: Float, top: Float, width: Float, p: TextPaint, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): Float {
            val layout = StaticLayout.Builder.obtain(s, 0, s.length, p, width.toInt().coerceAtLeast(1))
                .setAlignment(align)
                .setLineSpacing(0f, 1.1f)
                .build()
            c.save()
            c.translate(x, top)
            layout.draw(c)
            c.restore()
            return layout.height.toFloat()
        }

        private fun rule() {
            c.drawLine(M, y, W - M, y, Paint().apply { color = RULE; strokeWidth = 0.8f })
        }

        private fun section(title: String) {
            y += 14f
            y += text(title.uppercase(Locale.getDefault()), M, y, W - 2 * M, paint(9f, MUTED, bold = true))
            y += 3f
            rule()
            y += 6f
        }

        private fun s(id: Int, vararg args: Any) = ctx.getString(id, *args)

        fun draw(p: CertificatePayload, code: String?, check: VerificationResult?, logo: Bitmap?) {
            // ── Header band ───────────────────────────────────────────────
            val bandH = 78f
            c.drawRect(0f, 0f, W.toFloat(), bandH, Paint().apply { color = BAND })
            var textX = M
            if (logo != null) {
                val box = 54f
                val scale = minOf(box / logo.width, box / logo.height)
                val lw = logo.width * scale
                val lh = logo.height * scale
                val dst = RectF(M, (bandH - lh) / 2, M + lw, (bandH + lh) / 2)
                c.drawBitmap(logo, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                textX = M + box + 12f
            }
            val title = p.shopName ?: s(R.string.cert_pdf_title)
            val sub = when {
                p.shopName != null && p.shopContact != null -> p.shopContact
                p.shopName != null -> s(R.string.cert_pdf_title)
                else -> s(R.string.cert_pdf_subtitle)
            }
            val th = text(title, textX, 18f, W - M - textX, paint(20f, 0xFFFFFFFF.toInt(), bold = true))
            text(sub, textX, 18f + th + 2f, W - M - textX, paint(10f, 0xFFCFE3E8.toInt()))
            if (p.shopName != null) {
                text(s(R.string.cert_pdf_title), M, bandH + 6f, W - 2 * M, paint(9f, MUTED), Layout.Alignment.ALIGN_OPPOSITE)
            }
            y = bandH + 22f

            // ── Device and score ──────────────────────────────────────────
            val leftW = W - 2 * M - 150f
            val top = y
            y += text("${p.manufacturer} ${p.model}", M, y, leftW, paint(18f, bold = true))
            if (p.label != null) y += text(p.label, M, y + 2f, leftW, paint(11f, MUTED, bold = true)) + 2f
            y += text(s(R.string.cert_pdf_android, p.androidVersion, p.securityPatch), M, y + 3f, leftW, paint(10f, MUTED)) + 3f
            val date = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(Date(p.createdAtMs))
            y += text(s(R.string.cert_pdf_created, date), M, y + 2f, leftW, paint(10f, MUTED)) + 2f

            val scoreColor = when {
                p.healthScore >= 85 -> GOOD
                p.healthScore >= 65 -> FAIR
                else -> POOR
            }
            val box = RectF(W - M - 140f, top - 4f, W - M, top + 62f)
            c.drawRoundRect(box, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scoreColor })
            text(s(R.string.cert_pdf_score_label), box.left, box.top + 7f, box.width(), paint(9f, 0xFFFFFFFF.toInt()), Layout.Alignment.ALIGN_CENTER)
            text("${p.healthScore}/100", box.left, box.top + 20f, box.width(), paint(26f, 0xFFFFFFFF.toInt(), bold = true), Layout.Alignment.ALIGN_CENTER)
            y = maxOf(y, box.bottom) + 4f

            // ── Facts ─────────────────────────────────────────────────────
            section(s(R.string.cert_pdf_section_condition))
            val facts = ArrayList<Pair<String, String>>()
            facts += s(R.string.cert_pdf_battery_health) to (p.batteryHealthPercent?.let { "$it%" } ?: s(R.string.cert_pdf_not_readable))
            p.batteryCycles?.let { facts += s(R.string.cert_pdf_battery_cycles) to "$it" }
            p.drainPerHour?.let {
                facts += s(R.string.cert_pdf_drain) to String.format(Locale.getDefault(), "%.1f %%/h", it)
            }
            if (p.batteryDesignMah != null || p.batteryMeasuredMah != null) {
                facts += s(R.string.cert_pdf_battery_capacity) to
                    "${p.batteryMeasuredMah?.let { "$it" } ?: "—"} / ${p.batteryDesignMah?.let { "$it mAh" } ?: "—"}"
            }
            if (p.batteryCondition.isNotBlank()) facts += s(R.string.cert_pdf_battery_condition) to p.batteryCondition
            facts += s(R.string.cert_pdf_storage) to String.format(Locale.getDefault(), "%.0f GB (%.0f GB used)", p.storageTotalGb, p.storageUsedGb)
            p.flashLifeUsed?.let { facts += s(R.string.cert_pdf_flash_wear) to it }
            p.bootloaderLocked?.let {
                facts += s(R.string.cert_pdf_bootloader) to s(if (it) R.string.cert_pdf_locked else R.string.cert_pdf_unlocked)
            }
            if (p.encryption.isNotBlank()) facts += s(R.string.cert_pdf_encryption) to p.encryption
            val colW = (W - 2 * M - 20f) / 2
            facts.chunked(2).forEach { row ->
                var rowH = 0f
                row.forEachIndexed { i, (k, v) ->
                    val x = M + i * (colW + 20f)
                    val kh = text(k, x, y, colW * 0.55f, paint(10f, MUTED))
                    val vh = text(v, x + colW * 0.55f, y, colW * 0.45f, paint(10f, bold = true), Layout.Alignment.ALIGN_OPPOSITE)
                    rowH = maxOf(rowH, kh, vh)
                }
                y += rowH + 5f
            }

            // ── Checkup ───────────────────────────────────────────────────
            section(s(R.string.cert_pdf_section_checkup, p.checkupPassed, p.checkupFailed))
            CheckupTest.entries.chunked(2).forEach { row ->
                row.forEachIndexed { i, t ->
                    val x = M + i * (colW + 20f)
                    val status = p.checkup[t.name]
                    val (mark, color) = when (status) {
                        CheckStatus.PASS.name -> s(R.string.cert_pdf_pass) to GOOD
                        CheckStatus.FAIL.name -> s(R.string.cert_pdf_fail) to POOR
                        CheckStatus.SKIPPED.name -> s(R.string.cert_pdf_skipped) to MUTED
                        else -> s(R.string.cert_pdf_not_tested) to MUTED
                    }
                    text(ctx.getString(checkupTitle(t)), x, y, colW * 0.65f, paint(10f))
                    text(mark, x + colW * 0.65f, y, colW * 0.35f, paint(10f, color, bold = true), Layout.Alignment.ALIGN_OPPOSITE)
                }
                y += 16f
            }

            // ── Score breakdown ───────────────────────────────────────────
            val costs = p.deductions.filter { it.second > 0 }
            // Zero-point entries are checks that could not be made (battery
            // wear unreadable): a score of 100 must not read as proof of them.
            val unchecked = p.deductions.filter { it.second == 0 }
            section(s(R.string.cert_pdf_section_score))
            unchecked.forEach { (factor, _, _) ->
                val label = HealthFactor.entries.firstOrNull { it.name == factor }?.let { ctx.getString(factorLabel(it)) } ?: factor
                y += text(s(R.string.cert_pdf_not_checked, label), M, y, W - 2 * M, paint(10f, FAIR)) + 3f
            }
            if (costs.isEmpty()) {
                y += text(s(R.string.cert_pdf_no_deductions), M, y, W - 2 * M, paint(10f)) + 4f
            } else {
                costs.forEach { (factor, points, detail) ->
                    val label = HealthFactor.entries.firstOrNull { it.name == factor }?.let { ctx.getString(factorLabel(it)) } ?: factor
                    val line = if (detail.isNotBlank()) "$label ($detail)" else label
                    val h = text(line, M, y, W - 2 * M - 50f, paint(10f))
                    text("−$points", W - M - 50f, y, 50f, paint(10f, POOR, bold = true), Layout.Alignment.ALIGN_OPPOSITE)
                    y += h + 3f
                }
            }

            // ── Verification ──────────────────────────────────────────────
            section(s(R.string.cert_pdf_section_verify))
            if (code != null && check != null && check.verdict != Verdict.INVALID) {
                y += text(s(R.string.cert_pdf_code, code), M, y, W - 2 * M, paint(14f, bold = true)) + 4f
                fun yes(kind: VerificationCheck.Kind) = check.checks.firstOrNull { it.kind == kind }?.ok == true
                val facts2 = listOf(
                    s(R.string.cert_pdf_hw_key) to yes(VerificationCheck.Kind.HARDWARE_KEY),
                    s(R.string.cert_pdf_verified_boot) to yes(VerificationCheck.Kind.VERIFIED_BOOT),
                    s(R.string.cert_pdf_official_app) to yes(VerificationCheck.Kind.GENUINE_APP)
                )
                y += text(
                    facts2.joinToString("   ·   ") { (k, ok) -> "$k: " + s(if (ok) R.string.cert_pdf_yes else R.string.cert_pdf_no) },
                    M, y, W - 2 * M, paint(10f)
                ) + 6f
                y += text(s(R.string.cert_pdf_how_to_verify), M, y, W - 2 * M, paint(9.5f, MUTED)) + 4f
            } else {
                y += text(s(R.string.cert_pdf_unsigned), M, y, W - 2 * M, paint(10f, POOR, bold = true)) + 4f
            }

            // ── Footer ────────────────────────────────────────────────────
            val footer = s(R.string.cert_pdf_footer, p.appVersion)
            text(footer, M, H - 44f, W - 2 * M, paint(8f, MUTED))
        }
    }
}
