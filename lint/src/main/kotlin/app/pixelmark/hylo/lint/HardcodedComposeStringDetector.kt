package app.pixelmark.hylo.lint

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import org.jetbrains.uast.UBinaryExpression
import org.jetbrains.uast.UBlockExpression
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.UIfExpression
import org.jetbrains.uast.ULiteralExpression
import org.jetbrains.uast.UMethod
import org.jetbrains.uast.UNamedExpression
import org.jetbrains.uast.UParameter
import org.jetbrains.uast.UParenthesizedExpression
import org.jetbrains.uast.UPolyadicExpression
import org.jetbrains.uast.UQualifiedReferenceExpression
import org.jetbrains.uast.USimpleNameReferenceExpression
import org.jetbrains.uast.USwitchClauseExpressionWithBody
import org.jetbrains.uast.USwitchExpression
import org.jetbrains.uast.UYieldExpression
import org.jetbrains.uast.UastBinaryOperator
import org.jetbrains.uast.getParentOfType

/**
 * Flags hardcoded user-facing string literals in Jetpack Compose `Text` / `BasicText` calls
 * and `contentDescription` / `stateDescription` accessibility parameters or semantics blocks.
 */
@Suppress("UnstableApiUsage")
class HardcodedComposeStringDetector : Detector(), SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(
        UCallExpression::class.java,
        UBinaryExpression::class.java,
        UParameter::class.java,
    )

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {

        override fun visitCallExpression(node: UCallExpression) {
            val valueArgs = node.valueArguments
            if (valueArgs.isEmpty()) return

            val methodName = node.methodName ?: return
            val hasAnyHardcodedArg = valueArgs.any { arg ->
                val expr = if (arg is UNamedExpression) arg.expression else arg
                containsHardcodedUserText(expr)
            }
            if (!hasAnyHardcodedArg) return

            if (isInsidePreview(node)) return

            val resolved = node.resolve()

            if (methodName == "Text" || methodName == "BasicText") {
                val isComposeText = resolved == null || isComposeTextFunction(resolved.containingClass?.qualifiedName)
                if (isComposeText) {
                    val textArg = findArgument(node, resolved, parameterName = "text", position = 0)
                    if (textArg != null && containsHardcodedUserText(textArg)) {
                        context.report(
                            issue = HARDCODED_COMPOSE_TEXT,
                            scope = textArg,
                            location = context.getLocation(textArg),
                            message = "Hardcoded string literal in Compose $methodName; use stringResource() or pluralStringResource().",
                        )
                    }
                }
            }

            // Inspect accessibility description arguments on any call
            val reportedArgs = HashSet<UExpression>()
            if (resolved != null) {
                resolved.parameterList.parameters.forEachIndexed { index, param ->
                    val paramName = param.name
                    if (isAccessibilityDescriptionName(paramName)) {
                        val argExpr = node.getArgumentForParameter(index)
                        if (argExpr != null && reportedArgs.add(argExpr) && containsHardcodedUserText(argExpr)) {
                            context.report(
                                issue = HARDCODED_CONTENT_DESCRIPTION,
                                scope = argExpr,
                                location = context.getLocation(argExpr),
                                message = "Hardcoded string literal in $paramName; use stringResource() or pass null for decorative icons.",
                            )
                        }
                    }
                }
            }
            for (arg in node.valueArguments) {
                val named = arg as? UNamedExpression ?: continue
                if (isAccessibilityDescriptionName(named.name)) {
                    val expr = named.expression
                    if (reportedArgs.add(expr) && containsHardcodedUserText(expr)) {
                        context.report(
                            issue = HARDCODED_CONTENT_DESCRIPTION,
                            scope = expr,
                            location = context.getLocation(expr),
                            message = "Hardcoded string literal in ${named.name}; use stringResource() or pass null for decorative icons.",
                        )
                    }
                }
            }
        }

        override fun visitBinaryExpression(node: UBinaryExpression) {
            if (node.operator != UastBinaryOperator.ASSIGN) return

            val targetName = when (val lhs = node.leftOperand) {
                is USimpleNameReferenceExpression -> lhs.identifier
                is UQualifiedReferenceExpression -> lhs.resolvedName ?: (lhs.selector as? USimpleNameReferenceExpression)?.identifier
                else -> null
            } ?: return

            if (!isAccessibilityDescriptionName(targetName)) return

            val rhs = node.rightOperand
            if (!containsHardcodedUserText(rhs)) return
            if (isInsidePreview(node)) return

            context.report(
                issue = HARDCODED_CONTENT_DESCRIPTION,
                scope = rhs,
                location = context.getLocation(rhs),
                message = "Hardcoded string literal assigned to $targetName; use stringResource().",
            )
        }

        override fun visitParameter(node: UParameter) {
            val defaultExpr = node.uastInitializer ?: return
            if (!isAccessibilityDescriptionName(node.name)) return
            val enclosingMethod = node.getParentOfType<UMethod>() ?: return
            if (isInsidePreview(enclosingMethod)) return
            if (!hasComposableAnnotation(enclosingMethod)) return

            if (containsHardcodedUserText(defaultExpr)) {
                context.report(
                    issue = HARDCODED_CONTENT_DESCRIPTION,
                    scope = defaultExpr,
                    location = context.getLocation(defaultExpr),
                    message = "Hardcoded string default for ${node.name}; use stringResource() in @Composable default parameter.",
                )
            }
        }
    }

    private fun isComposeTextFunction(qualifiedOwner: String?): Boolean {
        if (qualifiedOwner == null) return true
        return qualifiedOwner.startsWith("androidx.compose.material3.") ||
            qualifiedOwner.startsWith("androidx.compose.material.") ||
            qualifiedOwner.startsWith("androidx.compose.foundation.text.")
    }

    private fun isAccessibilityDescriptionName(name: String?): Boolean {
        if (name == null) return false
        return name == "contentDescription" ||
            name == "stateDescription" ||
            name.endsWith("ContentDescription")
    }

    private fun isInsidePreview(element: UElement): Boolean {
        val method = element as? UMethod ?: element.getParentOfType<UMethod>() ?: return false
        return method.uAnnotations.any { ann ->
            val qName = ann.qualifiedName
            qName == "androidx.compose.ui.tooling.preview.Preview" ||
                qName?.endsWith(".Preview") == true
        }
    }

    private fun hasComposableAnnotation(method: UMethod): Boolean =
        method.uAnnotations.any { ann ->
            val qName = ann.qualifiedName
            qName == "androidx.compose.runtime.Composable" ||
                qName?.endsWith(".Composable") == true
        }

    private fun findArgument(
        call: UCallExpression,
        resolved: com.intellij.psi.PsiMethod?,
        parameterName: String,
        position: Int,
    ): UExpression? {
        if (resolved != null) {
            val idx = resolved.parameterList.parameters.indexOfFirst { it.name == parameterName }
            if (idx >= 0) {
                call.getArgumentForParameter(idx)?.let { return it }
            }
        }
        for (arg in call.valueArguments) {
            if (arg is UNamedExpression && arg.name == parameterName) {
                return arg.expression
            }
        }
        val positional = call.valueArguments.getOrNull(position)
        return if (positional != null && positional !is UNamedExpression) positional else null
    }

    private fun containsHardcodedUserText(expression: UExpression): Boolean = when (expression) {
        is UParenthesizedExpression -> containsHardcodedUserText(expression.expression)
        is UYieldExpression -> expression.expression?.let(::containsHardcodedUserText) == true
        is UBlockExpression -> expression.expressions.lastOrNull()?.let(::containsHardcodedUserText) == true
        is ULiteralExpression -> {
            val value = expression.value as? String ?: return false
            hasAlphabeticText(value)
        }
        is UPolyadicExpression -> {
            expression.operands.any { containsHardcodedUserText(it) }
        }
        is UIfExpression -> {
            (expression.thenExpression?.let(::containsHardcodedUserText) == true) ||
                (expression.elseExpression?.let(::containsHardcodedUserText) == true)
        }
        is USwitchExpression -> {
            expression.body.expressions.any { clause ->
                val switchClause = clause as? USwitchClauseExpressionWithBody ?: return@any false
                switchClause.body.expressions.any { containsHardcodedUserText(it) }
            }
        }
        else -> false
    }

    private fun hasAlphabeticText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.any { it.isLetter() }
    }

    companion object {
        val HARDCODED_COMPOSE_TEXT: Issue = Issue.create(
            id = "HardcodedComposeText",
            briefDescription = "Hardcoded string literal in Compose Text",
            explanation = """
                User-facing text rendered with Jetpack Compose `Text` or `BasicText` must come from \
                Android string or plural resources (`stringResource` / `pluralStringResource`) so \
                the app can be localized cleanly.
            """.trimIndent(),
            category = Category.I18N,
            priority = 7,
            severity = Severity.ERROR,
            implementation = Implementation(
                HardcodedComposeStringDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )

        val HARDCODED_CONTENT_DESCRIPTION: Issue = Issue.create(
            id = "HardcodedContentDescription",
            briefDescription = "Hardcoded string literal in Compose accessibility description",
            explanation = """
                Accessibility labels (`contentDescription`, `stateDescription`) must come from \
                Android string resources (`stringResource`) or be `null` for purely decorative elements.
            """.trimIndent(),
            category = Category.I18N,
            priority = 7,
            severity = Severity.ERROR,
            implementation = Implementation(
                HardcodedComposeStringDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
