package com.example.pocketledger.util

import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.data.model.TransactionWithCategory
import java.time.LocalDate

object CsvExporter {
    /**
     * 生成带 UTF-8 BOM 的 CSV 文本，便于 Excel 直接打开中文不乱码
     */
    fun toCsv(records: List<TransactionWithCategory>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine("日期,类型,分类,金额(元),备注")
        for (item in records) {
            val tx = item.transaction
            val dateStr = FormatUtils.formatFullDate(LocalDate.ofEpochDay(tx.dateEpochDay))
            val typeStr = if (tx.type == TransactionType.EXPENSE) "支出" else "收入"
            val categoryStr = escapeCsv(item.category.name)
            val amountStr = FormatUtils.formatPlainYuan(tx.amountCents)
            val noteStr = escapeCsv(tx.note)
            sb.appendLine("$dateStr,$typeStr,$categoryStr,$amountStr,$noteStr")
        }
        return sb.toString()
    }

    private fun escapeCsv(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
        return if (needsQuotes) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }
}
