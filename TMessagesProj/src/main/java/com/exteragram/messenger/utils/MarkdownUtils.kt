// Mogram: просмотр кода плагина блоками по maxLength символов.
package com.exteragram.messenger.utils

import org.telegram.tgnet.tl.TL_iv

object MarkdownUtils {
    @JvmStatic
    fun appendPreformattedBlocks(blocks: MutableList<TL_iv.PageBlock>, text: String, language: String, maxLength: Int) {
        for (chunk in text.ifEmpty { " " }.chunked(maxOf(1, maxLength))) {
            val block = TL_iv.pageBlockPreformatted()
            block.text = TL_iv.textPlain().also { it.text = chunk }
            block.language = language
            blocks.add(block)
        }
    }
}
