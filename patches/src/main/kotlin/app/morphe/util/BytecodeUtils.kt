/*
 * Ported from the standalone gphotos-ultimate source tree
 * (patches/src/main/kotlin/app/morphe/util/BytecodeUtils.kt).
 *
 * Only the helpers that the consolidated morphe-patches-library 2.3.3 / patcher 2.8.2
 * dependency set does not already provide live here.
 */
@file:Suppress("CONTEXT_RECEIVERS_DEPRECATED")

package app.morphe.util

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.SwitchPayload

/**
 * Same as the library single-argument helper, but allows selecting a different
 * extension method name than `isPatchIncluded`.
 *
 * The library overload takes only the class descriptor, so this variant is declared
 * without a default value to keep the one-argument call site unambiguous.
 */
context(patchContext: BytecodePatchContext)
internal fun setExtensionIsPatchIncluded(
    patchExtensionClassType: String,
    methodName: String,
) = with(patchContext) {
    val returnType = "Z"

    val fingerprint = Fingerprint(
        definingClass = patchExtensionClassType,
        name = methodName,
        returnType = returnType,
        parameters = listOf(),
        custom = { method, _ ->
            AccessFlags.STATIC.isSet(method.accessFlags)
        }
    )

    if (fingerprint.methodOrNull == null) {
        throw PatchException(
            "Could not find required extension method: $patchExtensionClassType->$methodName()$returnType"
        )
    }

    fingerprint.method.returnEarly(true)
}

/**
 * Static D8/R8 parameter-register clobber checks for return-site bytecode hooks.
 *
 * D8/R8 frequently reuses incoming parameter registers (p0..pN) for unrelated temporaries
 * after their last read. Injecting `invoke-static { pK }` right before a `return*` instruction
 * will fail ART verification if `pK` was overwritten on any execution path reaching that return.
 */
object ReturnVoidSafety {
    fun parameterRegister(method: Method, paramIndex: Int): Int? {
        val impl = method.implementation ?: return null
        val isStatic = AccessFlags.STATIC.isSet(method.accessFlags)
        var paramRegCount = if (isStatic) 0 else 1
        for (type in method.parameterTypes) {
            paramRegCount += if (type == "J" || type == "D") 2 else 1
        }
        val firstParamReg = impl.registerCount - paramRegCount
        val target = firstParamReg + paramIndex
        return if (target in firstParamReg until impl.registerCount) target else null
    }

    /**
     * Returns true iff incoming parameter register [paramIndex] (`pN`, 0-based including `this`
     * on instance methods) is guaranteed un-overwritten along every CFG path reaching [insertIndex].
     */
    fun isParameterSafeAt(method: Method, insertIndex: Int, paramIndex: Int): Boolean {
        val impl = method.implementation ?: return false
        val insns = impl.instructions.toList()
        if (insertIndex !in insns.indices) return false
        val targetReg = parameterRegister(method, paramIndex) ?: return false

        val n = insns.size
        val insnOffset = IntArray(n)
        val offsetToIdx = HashMap<Int, Int>(n * 2)
        var pc = 0
        for (i in 0 until n) {
            insnOffset[i] = pc
            offsetToIdx[pc] = i
            pc += insns[i].codeUnits
        }
        val preds = Array(n) { ArrayList<Int>(2) }
        for (i in 0 until n) {
            val ins = insns[i]
            val op = ins.opcode
            val isPayload = op == Opcode.PACKED_SWITCH_PAYLOAD ||
                op == Opcode.SPARSE_SWITCH_PAYLOAD || op == Opcode.ARRAY_PAYLOAD
            if (isPayload) continue
            val isTerminator = op == Opcode.RETURN_VOID || op == Opcode.RETURN ||
                op == Opcode.RETURN_WIDE || op == Opcode.RETURN_OBJECT ||
                op == Opcode.THROW || op == Opcode.GOTO || op == Opcode.GOTO_16 || op == Opcode.GOTO_32
            if (!isTerminator && i + 1 < n) {
                preds[i + 1].add(i)
            }
            if (op == Opcode.PACKED_SWITCH || op == Opcode.SPARSE_SWITCH) {
                val payloadIdx = offsetToIdx[insnOffset[i] + (ins as OffsetInstruction).codeOffset]
                val payload = payloadIdx?.let { insns[it] as? SwitchPayload }
                payload?.switchElements?.forEach { elem ->
                    offsetToIdx[insnOffset[i] + elem.offset]?.let { preds[it].add(i) }
                }
            } else if (ins is OffsetInstruction) {
                offsetToIdx[insnOffset[i] + ins.codeOffset]?.let { preds[it].add(i) }
            }
            for (tb in impl.tryBlocks) {
                if (insnOffset[i] in tb.startCodeAddress until (tb.startCodeAddress + tb.codeUnitCount)) {
                    for (eh in tb.exceptionHandlers) {
                        offsetToIdx[eh.handlerCodeAddress]?.let { preds[it].add(i) }
                    }
                }
            }
        }

        val visited = BooleanArray(n)
        val queue = ArrayDeque<Int>()
        for (p in preds[insertIndex]) {
            if (!visited[p]) {
                visited[p] = true
                queue.add(p)
            }
        }
        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            if (writesRegister(insns[idx], targetReg)) return false
            for (p in preds[idx]) {
                if (!visited[p]) {
                    visited[p] = true
                    queue.add(p)
                }
            }
        }
        return true
    }

    /**
     * Returns all instruction indices with [returnOpcode] in descending order where every
     * [paramIndices] is guaranteed un-clobbered (safe for reverse-order `addInstructions`).
     */
    fun findSafeReturnIndices(
        method: Method,
        returnOpcode: Opcode = Opcode.RETURN_VOID,
        vararg paramIndices: Int,
    ): List<Int> {
        val insns = method.implementation?.instructions?.toList() ?: return emptyList()
        val safe = ArrayList<Int>()
        for (i in insns.indices.reversed()) {
            if (insns[i].opcode == returnOpcode &&
                paramIndices.all { isParameterSafeAt(method, i, it) }
            ) {
                safe.add(i)
            }
        }
        return safe
    }

    private fun writesRegister(ins: Instruction, targetReg: Int): Boolean {
        val op = ins.opcode
        if (!op.setsRegister() && !op.setsWideRegister()) return false
        val destReg = (ins as? OneRegisterInstruction)?.registerA ?: return false
        return if (op.setsWideRegister()) {
            destReg == targetReg || destReg + 1 == targetReg
        } else {
            destReg == targetReg
        }
    }
}
