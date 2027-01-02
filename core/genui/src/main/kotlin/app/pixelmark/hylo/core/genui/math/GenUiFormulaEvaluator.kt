package app.pixelmark.hylo.core.genui.math

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Pure Kotlin recursive-descent arithmetic, math, and financial formula evaluator for GenUI
 * `calculator` and `simulate` blocks (`W2-D7`, `W2-D10`).
 *
 * - Zero `ScriptEngine`, zero WebView, zero reflection.
 * - Bounded expression length (`<= 300` chars), bounded recursion depth (`<= 30`), and bounded
 *   evaluation operation budget (`<= 5_000` operations) so hostile formulas fail fast to `null`.
 * - Supports `+`, `-`, `*`, `/`, `^` (right-associative; `-2 ^ 2 == -4`), comparisons
 *   (`<`, `<=`, `>`, `>=`, `==`, `!=` -> `1.0` / `0.0`), parentheses, variable bindings, standard
 *   math functions (`min`, `max`, `abs`, `round`, `floor`, `ceil`, `sqrt`, `pow`, `log`, `exp`),
 *   and `hermes-genui` helpers (`if`, `pct`, `emi`, `sip`, `sip_value`, `balance`,
 *   `principal_paid`, `interest_paid`, `prepay_years`, `prepay_interest`).
 */
object GenUiFormulaEvaluator {
    const val MAX_FORMULA_LENGTH: Int = 300
    const val MAX_RECURSION_DEPTH: Int = 30
    const val DEFAULT_OPERATION_BUDGET: Int = 5_000
    private const val MAX_LOAN_YEARS: Double = 100.0

    private val HELPER_ARITY: Map<String, IntRange> = mapOf(
        "min" to 1..10,
        "max" to 1..10,
        "abs" to 1..1,
        "round" to 1..2,
        "floor" to 1..1,
        "ceil" to 1..1,
        "sqrt" to 1..1,
        "pow" to 2..2,
        "log" to 1..2,
        "exp" to 1..1,
        "if" to 3..3,
        "pct" to 2..2,
        "emi" to 3..3,
        "sip" to 3..3,
        "sip_value" to 3..3,
        "balance" to 4..4,
        "principal_paid" to 4..4,
        "interest_paid" to 4..4,
        "prepay_years" to 4..4,
        "prepay_interest" to 4..4,
    )

    private val TOKEN_REGEX = Regex(
        """\s*(?:((?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)|([A-Za-z_][A-Za-z0-9_]*)|(<=|>=|==|!=|[-+*/^(),<>]))""",
    )

    sealed interface FormulaAst {
        data class NumberLiteral(val value: Double) : FormulaAst
        data class Variable(val name: String) : FormulaAst
        data class Negate(val operand: FormulaAst) : FormulaAst
        data class Binary(val op: String, val left: FormulaAst, val right: FormulaAst) : FormulaAst
        data class Call(val functionName: String, val args: List<FormulaAst>) : FormulaAst
    }

    class OperationBudget(var remaining: Int = DEFAULT_OPERATION_BUDGET) {
        fun spend(cost: Int = 1) {
            remaining -= cost
            if (remaining < 0) {
                throw FormulaEvaluationException("Formula operation budget exhausted.")
            }
        }
    }

    private class FormulaEvaluationException(message: String) : RuntimeException(message)

    fun isHelperFunction(name: String): Boolean = HELPER_ARITY.containsKey(name)

    fun parseOrNull(formula: String?): FormulaAst? {
        if (formula.isNullOrBlank() || formula.length > MAX_FORMULA_LENGTH) return null
        return try {
            val tokens = tokenize(formula)
            if (tokens.isEmpty()) return null
            Parser(tokens).parseComplete()
        } catch (_: FormulaEvaluationException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun evaluate(
        formula: String?,
        variables: Map<String, Double> = emptyMap(),
        budget: OperationBudget = OperationBudget(),
    ): Double? {
        val ast = parseOrNull(formula) ?: return null
        return evaluate(ast = ast, variables = variables, budget = budget)
    }

    fun evaluate(
        ast: FormulaAst,
        variables: Map<String, Double> = emptyMap(),
        budget: OperationBudget = OperationBudget(),
    ): Double? {
        return try {
            val result = evalNode(ast, variables, budget, depth = 0)
            if (result.isFinite()) {
                // Normalize -0.0 to 0.0 for deterministic display and assertions.
                if (result == 0.0) 0.0 else result
            } else {
                null
            }
        } catch (_: FormulaEvaluationException) {
            null
        }
    }

    private fun tokenize(text: String): List<String> {
        if (text.length > MAX_FORMULA_LENGTH) {
            throw FormulaEvaluationException("Formula exceeds $MAX_FORMULA_LENGTH characters.")
        }
        val tokens = mutableListOf<String>()
        var cursor = 0
        val length = text.length
        while (cursor < length) {
            while (cursor < length && text[cursor].isWhitespace()) {
                cursor++
            }
            if (cursor >= length) break
            val match = TOKEN_REGEX.matchAt(text, cursor)
                ?: throw FormulaEvaluationException("Unexpected character at index $cursor.")
            val token = match.groups[1]?.value
                ?: match.groups[2]?.value
                ?: match.groups[3]?.value
                ?: throw FormulaEvaluationException("Malformed token at index $cursor.")
            tokens += token
            cursor = match.range.last + 1
        }
        return tokens
    }

    private class Parser(private val tokens: List<String>) {
        private var index = 0
        private var depth = 0

        fun parseComplete(): FormulaAst {
            val root = parseComparison()
            if (index < tokens.size) {
                throw FormulaEvaluationException("Unexpected trailing token '${tokens[index]}'.")
            }
            return root
        }

        private fun peek(): String? = tokens.getOrNull(index)

        private fun take(expected: String? = null): String {
            val current = tokens.getOrNull(index)
                ?: throw FormulaEvaluationException("Unexpected end of formula.")
            if (expected != null && current != expected) {
                throw FormulaEvaluationException("Expected '$expected' but got '$current'.")
            }
            index++
            return current
        }

        private inline fun <T> withDepth(block: () -> T): T {
            depth++
            if (depth > MAX_RECURSION_DEPTH) {
                throw FormulaEvaluationException("Formula exceeds max recursion depth $MAX_RECURSION_DEPTH.")
            }
            return try {
                block()
            } finally {
                depth--
            }
        }

        private fun parseComparison(): FormulaAst = withDepth {
            val left = parseSum()
            val op = peek()
            if (op == "<" || op == "<=" || op == ">" || op == ">=" || op == "==" || op == "!=") {
                take()
                FormulaAst.Binary(op = op, left = left, right = parseSum())
            } else {
                left
            }
        }

        private fun parseSum(): FormulaAst {
            var left = parseProduct()
            while (peek() == "+" || peek() == "-") {
                val op = take()
                left = FormulaAst.Binary(op = op, left = left, right = parseProduct())
            }
            return left
        }

        private fun parseProduct(): FormulaAst {
            var left = parseUnary()
            while (peek() == "*" || peek() == "/") {
                val op = take()
                left = FormulaAst.Binary(op = op, left = left, right = parseUnary())
            }
            return left
        }

        // Unary minus binds looser than exponentiation (`-2 ^ 2 == -(2 ^ 2) == -4`), while right-hand
        // exponent operands still allow unary signs (`2 ^ -1 == 0.5`).
        private fun parseUnary(): FormulaAst = withDepth {
            when (peek()) {
                "-" -> {
                    take()
                    FormulaAst.Negate(parseUnary())
                }
                "+" -> {
                    take()
                    parseUnary()
                }
                else -> parsePower()
            }
        }

        private fun parsePower(): FormulaAst = withDepth {
            val base = parsePrimary()
            if (peek() == "^") {
                take()
                FormulaAst.Binary(op = "^", left = base, right = parseUnary())
            } else {
                base
            }
        }

        private fun parsePrimary(): FormulaAst = withDepth {
            val token = take()
            val firstChar = token[0]
            when {
                firstChar.isDigit() || firstChar == '.' -> {
                    val parsed = token.toDoubleOrNull()
                        ?: throw FormulaEvaluationException("Invalid number '$token'.")
                    if (!parsed.isFinite()) {
                        throw FormulaEvaluationException("Non-finite literal '$token'.")
                    }
                    FormulaAst.NumberLiteral(parsed)
                }

                token == "(" -> {
                    val inner = parseComparison()
                    take(")")
                    inner
                }

                firstChar.isLetter() || firstChar == '_' -> {
                    if (peek() != "(") {
                        FormulaAst.Variable(token)
                    } else {
                        val arity = HELPER_ARITY[token]
                            ?: throw FormulaEvaluationException("Unknown helper '$token()'.")
                        take("(")
                        if (peek() == ")") {
                            throw FormulaEvaluationException("Helper '$token()' requires arguments.")
                        }
                        val args = mutableListOf(parseComparison())
                        while (peek() == ",") {
                            take(",")
                            args += parseComparison()
                        }
                        take(")")
                        if (args.size !in arity) {
                            throw FormulaEvaluationException(
                                "Helper '$token()' expects $arity arguments, got ${args.size}.",
                            )
                        }
                        FormulaAst.Call(functionName = token, args = args)
                    }
                }

                else -> throw FormulaEvaluationException("Unexpected token '$token'.")
            }
        }
    }

    private fun evalNode(
        node: FormulaAst,
        variables: Map<String, Double>,
        budget: OperationBudget,
        depth: Int,
    ): Double {
        if (depth > MAX_RECURSION_DEPTH) {
            throw FormulaEvaluationException("Evaluation exceeded max depth $MAX_RECURSION_DEPTH.")
        }
        budget.spend()
        return when (node) {
            is FormulaAst.NumberLiteral -> node.value
            is FormulaAst.Variable -> {
                val bound = variables[node.name]
                    ?: throw FormulaEvaluationException("Unbound variable '${node.name}'.")
                if (!bound.isFinite()) {
                    throw FormulaEvaluationException("Non-finite variable '${node.name}'.")
                }
                bound
            }
            is FormulaAst.Negate -> {
                val negated = -evalNode(node.operand, variables, budget, depth + 1)
                if (!negated.isFinite()) throw FormulaEvaluationException("Non-finite negated value.")
                negated
            }
            is FormulaAst.Binary -> {
                val left = evalNode(node.left, variables, budget, depth + 1)
                val right = evalNode(node.right, variables, budget, depth + 1)
                val result = evalBinary(node.op, left, right)
                if (!result.isFinite()) throw FormulaEvaluationException("Non-finite result for '${node.op}'.")
                result
            }
            is FormulaAst.Call -> {
                if (node.functionName == "if") {
                    val cond = evalNode(node.args[0], variables, budget, depth + 1)
                    if (!cond.isFinite()) throw FormulaEvaluationException("Non-finite if() condition.")
                    if (cond != 0.0) {
                        evalNode(node.args[1], variables, budget, depth + 1)
                    } else {
                        evalNode(node.args[2], variables, budget, depth + 1)
                    }
                } else {
                    val evaluatedArgs = node.args.map { arg ->
                        evalNode(arg, variables, budget, depth + 1)
                    }
                    val result = evalHelper(node.functionName, evaluatedArgs, budget)
                    if (!result.isFinite()) {
                        throw FormulaEvaluationException("Non-finite result from '${node.functionName}()'.")
                    }
                    result
                }
            }
        }
    }

    private fun evalBinary(op: String, a: Double, b: Double): Double = when (op) {
        "+" -> a + b
        "-" -> a - b
        "*" -> a * b
        "/" -> safeDivide(a, b)
        "^" -> a.pow(b)
        "<" -> if (a < b) 1.0 else 0.0
        "<=" -> if (a <= b) 1.0 else 0.0
        ">" -> if (a > b) 1.0 else 0.0
        ">=" -> if (a >= b) 1.0 else 0.0
        "==" -> if (a == b) 1.0 else 0.0
        "!=" -> if (a != b) 1.0 else 0.0
        else -> throw FormulaEvaluationException("Unknown binary operator '$op'.")
    }

    private fun safeDivide(a: Double, b: Double): Double {
        if (b == 0.0) throw FormulaEvaluationException("Division by zero.")
        return a / b
    }

    private fun evalHelper(
        fn: String,
        args: List<Double>,
        budget: OperationBudget,
    ): Double = when (fn) {
        "min" -> args.minOrNull() ?: throw FormulaEvaluationException("min() requires >= 1 arg.")
        "max" -> args.maxOrNull() ?: throw FormulaEvaluationException("max() requires >= 1 arg.")
        "abs" -> abs(args[0])
        "round" -> roundTo(args[0], args.getOrElse(1) { 0.0 })
        "floor" -> floor(args[0])
        "ceil" -> ceil(args[0])
        "sqrt" -> {
            if (args[0] < 0.0) throw FormulaEvaluationException("sqrt() of negative number.")
            sqrt(args[0])
        }
        "pow" -> args[0].pow(args[1])
        "log" -> {
            val x = args[0]
            if (x <= 0.0) throw FormulaEvaluationException("log() requires x > 0.")
            if (args.size == 1) {
                ln(x)
            } else {
                val base = args[1]
                if (base <= 0.0 || base == 1.0) throw FormulaEvaluationException("Invalid log() base.")
                ln(x) / ln(base)
            }
        }
        "exp" -> exp(args[0])
        "pct" -> safeDivide(args[0], args[1]) * 100.0
        "emi" -> emi(args[0], args[1], args[2])
        "sip", "sip_value" -> sip(args[0], args[1], args[2])
        "balance" -> loanBalance(args[0], args[1], args[2], args[3])
        "principal_paid" -> principalPaid(args[0], args[1], args[2], args[3])
        "interest_paid" -> interestPaid(args[0], args[1], args[2], args[3])
        "prepay_years" -> prepay(args[0], args[1], args[2], args[3], budget).first / 12.0
        "prepay_interest" -> prepay(args[0], args[1], args[2], args[3], budget).second
        else -> throw FormulaEvaluationException("Unknown helper '$fn()'.")
    }

    private fun roundTo(x: Double, digits: Double): Double {
        if (!x.isFinite() || !digits.isFinite()) {
            throw FormulaEvaluationException("Non-finite round() argument.")
        }
        val roundedDigits = digits.roundToLong().coerceIn(-12L, 12L).toInt()
        val scale = 10.0.pow(roundedDigits.toDouble())
        if (!scale.isFinite() || scale == 0.0) return x
        val scaled = x * scale
        // Match JS Math.round(v) (ties toward +Infinity: Math.floor(v + 0.5))
        return floor(scaled + 0.5) / scale
    }

    private fun termMonths(years: Double): Double {
        if (!years.isFinite() || years > MAX_LOAN_YEARS) {
            throw FormulaEvaluationException("Loan term exceeds $MAX_LOAN_YEARS years.")
        }
        return years * 12.0
    }

    private fun emi(principal: Double, ratePct: Double, years: Double): Double {
        val months = termMonths(years)
        if (months <= 0.0) throw FormulaEvaluationException("emi() requires years > 0.")
        val monthlyRate = ratePct / 12.0 / 100.0
        if (monthlyRate == 0.0) return principal / months
        val growth = (1.0 + monthlyRate).pow(months)
        return safeDivide(principal * monthlyRate * growth, growth - 1.0)
    }

    private fun sip(monthly: Double, ratePct: Double, years: Double): Double {
        val months = years * 12.0
        val monthlyRate = ratePct / 12.0 / 100.0
        if (monthlyRate == 0.0) return monthly * months
        return (monthly * (((1.0 + monthlyRate).pow(months) - 1.0) / monthlyRate)) * (1.0 + monthlyRate)
    }

    private fun loanBalance(
        principal: Double,
        ratePct: Double,
        years: Double,
        afterYears: Double,
    ): Double {
        val months = termMonths(years)
        if (months <= 0.0) throw FormulaEvaluationException("balance() requires years > 0.")
        val paid = afterYears * 12.0
        if (paid <= 0.0) return principal
        if (paid >= months) return 0.0
        val monthlyRate = ratePct / 12.0 / 100.0
        if (monthlyRate == 0.0) return principal * (1.0 - paid / months)
        val growth = (1.0 + monthlyRate).pow(paid)
        val monthlyPayment = emi(principal, ratePct, years)
        return max(0.0, principal * growth - (monthlyPayment * (growth - 1.0)) / monthlyRate)
    }

    private fun principalPaid(
        principal: Double,
        ratePct: Double,
        years: Double,
        afterYears: Double,
    ): Double = principal - loanBalance(principal, ratePct, years, afterYears)

    private fun interestPaid(
        principal: Double,
        ratePct: Double,
        years: Double,
        afterYears: Double,
    ): Double {
        val monthsPaid = min(max(afterYears * 12.0, 0.0), years * 12.0)
        return emi(principal, ratePct, years) * monthsPaid -
            principalPaid(principal, ratePct, years, afterYears)
    }

    private fun prepay(
        principal: Double,
        ratePct: Double,
        years: Double,
        yearlyExtra: Double,
        budget: OperationBudget,
    ): Pair<Int, Double> {
        if (yearlyExtra < 0.0) throw FormulaEvaluationException("yearlyExtra must be >= 0.")
        val monthly = emi(principal, ratePct, years)
        val monthlyRate = ratePct / 12.0 / 100.0
        val lastMonth = ceil(termMonths(years)).toInt()
        var owed = principal
        var interest = 0.0
        var months = 0
        while (owed > 0.005 && months < lastMonth) {
            budget.spend()
            months++
            val monthInterest = owed * monthlyRate
            interest += monthInterest
            owed = max(0.0, owed + monthInterest - monthly)
            if (months % 12 == 0) {
                owed = max(0.0, owed - yearlyExtra)
            }
        }
        return months to interest
    }
}
