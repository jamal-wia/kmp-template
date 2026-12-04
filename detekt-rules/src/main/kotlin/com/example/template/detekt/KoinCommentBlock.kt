package com.example.template.detekt

// detekt runs on kotlin-compiler-embeddable, which relocates the IntelliJ PSI classes under
// `org.jetbrains.kotlin.` — the plain `com.intellij.psi` package is not on this classpath.
import org.jetbrains.kotlin.com.intellij.psi.PsiComment
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.com.intellij.psi.PsiWhiteSpace
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtExpression

/**
 * The statement this call is the first token of: the call itself, or the infix/dot chain hanging off it
 * (`single { } bind X::class`, `single { }.bind(X::class)`). The climb goes up only while the parent begins at the
 * same offset, which is what stops it at an assignment, a `return`, an argument list or a declaration — a comment
 * above those describes them, not the definition inside.
 */
internal fun KtExpression.statementItStarts(): PsiElement {
    var current: PsiElement = this
    while (true) {
        val parent: PsiElement = current.parent ?: return current
        val continuesChain: Boolean = parent is KtExpression &&
            parent !is KtBlockExpression &&
            parent !is KtDeclaration &&
            parent.textRange.startOffset == current.textRange.startOffset
        if (!continuesChain) return current
        current = parent
    }
}

/**
 * The text of the comment block directly above this element, one entry per line, top to bottom, with the comment
 * markers (`//`, the block and KDoc delimiters and the leading `*`) removed and each line trimmed. Empty when nothing
 * stands directly above.
 *
 * "Directly above" is as strict as it was when the rule only wanted a comment to exist: the walk goes up through
 * the comment lines stacked directly above (each `//` line is a comment of its own, and a bare `//` between two of them
 * is spacing), and it stops — without taking what it stopped at — at a blank line, at code, and at a comment that
 * does not begin its own line, which is the trailing comment of the statement before.
 */
internal fun PsiElement.commentLinesAbove(): List<String> {
    val comments: MutableList<PsiComment> = mutableListOf()
    var below: PsiElement = this
    while (true) {
        val gap: PsiElement? = PsiTreeUtil.prevLeaf(below)
        if (gap !is PsiWhiteSpace || gap.lineBreaks() != 1) break
        // A KDoc is a subtree, so the leaf found is one of its tokens, not the comment.
        val comment: PsiComment = PsiTreeUtil.prevLeaf(gap)
            ?.let { PsiTreeUtil.getParentOfType(it, PsiComment::class.java, false) }
            ?: break
        if (!comment.beginsItsLine()) break
        comments += comment
        below = comment
    }
    return comments.asReversed().flatMap { comment: PsiComment -> comment.textLines() }
}

private fun PsiComment.textLines(): List<String> {
    if (text.startsWith("//")) return listOf(text.removePrefix("//").trim())
    val body: String = text.removePrefix("/**").removePrefix("/*").removeSuffix("*/")
    return body.lines().map { line: String -> line.trim().removePrefix("*").trim() }
}

private fun PsiComment.beginsItsLine(): Boolean {
    val before: PsiElement = PsiTreeUtil.prevLeaf(this) ?: return true
    return before is PsiWhiteSpace && before.lineBreaks() > 0
}

private fun PsiElement.lineBreaks(): Int = text.count { it == '\n' }
