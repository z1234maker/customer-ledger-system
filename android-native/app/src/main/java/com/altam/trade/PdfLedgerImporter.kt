package com.altam.trade

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.util.Locale

data class PdfLedgerSnapshot(val accounts: List<Account>, val importedOn: String)

object PdfLedgerImporter {
    fun parse(context: Context, uri: Uri): PdfLedgerSnapshot {
        PDFBoxResourceLoader.init(context)
        val input = context.contentResolver.openInputStream(uri)
            ?: error("تعذر فتح ملف PDF")
        input.use { stream ->
            PDDocument.load(stream).use { document ->
                require(!document.isEncrypted) { "ملف PDF محمي بكلمة مرور" }
                val stripper = PositionedLedgerStripper()
                stripper.sortByPosition = true
                val allText = stripper.getText(document)
                val rows = linkedMapOf<String, Account>()

                // The PDF writes each table column as a separate text block. Collecting
                // writeString() calls as independent rows splits one visual row into fragments.
                // Rebuild physical page lines from every positioned character before reading columns.
                for (line in stripper.positionedLines()) {
                    val name = column(line, 35f, 230f)
                    val number = digits(column(line, 230f, 305f)).filter { it.isDigit() }
                    val rawCurrency = column(line, 310f, 372f).replace(" ", "").replace("ﻻ", "لا")
                    if (name.isBlank() || number.length !in 4..12 || rawCurrency.isBlank()) continue

                    val currency = when {
                        rawCurrency.contains("يمني") && rawCurrency.contains("جديد") -> "YRN"
                        rawCurrency.contains("يمني") -> "YER"
                        rawCurrency.contains("سعودي") -> "SAR"
                        rawCurrency.contains("دولار") -> "USD"
                        else -> continue
                    }

                    val creditText = column(line, 372f, 460f)
                    val debitText = column(line, 460f, 545f)
                    val credit = parseAmount(creditText)
                    val debit = parseAmount(debitText)
                    if (creditText.isNotBlank() && credit == null) error("تعذر قراءة مبلغ الدائن للحساب: $number")
                    if (debitText.isNotBlank() && debit == null) error("تعذر قراءة مبلغ المدين للحساب: $number")
                    if (credit != null && debit != null) error("يوجد صف يحتوي مبلغاً في عمودي المدين والدائن: $number")
                    val balance = when {
                        credit != null -> credit
                        debit != null -> -debit
                        else -> null
                    }

                    val accountKey = "$number:$currency"
                    if (rows.containsKey(accountKey)) error("الحساب مكرر في الكشف: $accountKey")
                    rows[accountKey] = Account(
                        key = accountKey,
                        name = name.replace(Regex("\\s+"), " ").trim(),
                        balance = balance,
                        currency = currency,
                        number = number
                    )
                }

                require(rows.size >= 2) { "لم أتمكن من استخراج حسابات من هذا الملف. تأكد أنه كشف PDF نصي واضح." }
                val normalized = digits(allText)
                val dateMatch = Regex("(20\\d{2})\\s*/\\s*(\\d{1,2})\\s*/\\s*(\\d{1,2})").find(normalized)
                val importedOn = if (dateMatch != null) {
                    val (year, month, day) = dateMatch.destructured
                    "%04d-%02d-%02d".format(Locale.US, year.toInt(), month.toInt(), day.toInt())
                } else java.time.LocalDate.now().toString()
                return PdfLedgerSnapshot(rows.values.toList(), importedOn)
            }
        }
    }

    private class PositionedLedgerStripper : PDFTextStripper() {
        private val positions = mutableListOf<TextPosition>()

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (textPositions.isNotEmpty()) positions.addAll(textPositions)
        }

        fun positionedLines(): List<List<TextPosition>> {
            val sorted = positions.sortedBy { it.yDirAdj }
            val result = mutableListOf<MutableList<TextPosition>>()
            var lineY = Float.NaN
            for (position in sorted) {
                if (result.isEmpty() || kotlin.math.abs(position.yDirAdj - lineY) > 4.5f) {
                    result.add(mutableListOf())
                    lineY = position.yDirAdj
                }
                result.last().add(position)
                lineY = result.last().map { it.yDirAdj }.average().toFloat()
            }
            return result
        }
    }

    private fun column(line: List<TextPosition>, minX: Float, maxX: Float): String {
        val chars = line.filter {
            val x = it.x
            x >= minX && x < maxX && it.unicode.isNotEmpty()
        }.sortedByDescending { it.xDirAdj }
        if (chars.isEmpty()) return ""
        val out = StringBuilder()
        var previous: TextPosition? = null
        for (char in chars) {
            val prev = previous
            if (prev != null) {
                val gap = prev.x - (char.x + char.width)
                if (gap > 2.4f && out.isNotEmpty() && out.last() != ' ') out.append(' ')
            }
            out.append(char.unicode)
            previous = char
        }
        return out.toString().trim()
    }

    private fun digits(value: String): String = value
        .map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
                else -> ch
            }
        }.joinToString("")

    private fun parseAmount(raw: String): Double? {
        if (raw.isBlank()) return null
        val value = digits(raw).replace(" ", "")
            .replace("٬", "").replace("٫", ".")
            .replace("،", "").replace(",", "")
        if (value.isBlank() || !Regex("^\\d+(\\.\\d+)?$").matches(value)) return null
        return value.toDoubleOrNull()
    }
}
