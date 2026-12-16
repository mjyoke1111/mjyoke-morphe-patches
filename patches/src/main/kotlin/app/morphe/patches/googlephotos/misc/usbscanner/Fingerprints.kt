package app.morphe.patches.googlephotos.misc.usbscanner

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructionsOrNull
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.containsMethodCall
import app.morphe.util.containsStringConstant
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction51l
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction

internal const val LEGACY_200MB_LIMIT_BYTES: Long = 209_715_200L
internal const val RAISED_BACKUP_LIMIT_BYTES: Long = 10_737_418_240L

private val SIZE_LIMIT_EXCLUDED_CLASS_PREFIXES = listOf(
    "Lapp/morphe/extension/",
    "Lkotlin/",
    "Lkotlinx/",
    "Landroidx/",
    "Landroid/",
    "Lcom/google/common/",
    "Lokhttp3/",
    "Lorg/",
    "Ldalvik/",
    "Ljava/",
)

internal fun Method.referencesString(value: String): Boolean =
    containsStringConstant(value)

internal fun Method.callsAndroidFrameworkMethod(definingClass: String, methodName: String): Boolean =
    containsMethodCall(definingClass = definingClass, name = methodName)

internal fun ClassDef.hasMethodReferencingString(value: String): Boolean =
    methods.any { it.referencesString(value) }

internal fun ClassDef.isContentResolverWrapperClass(): Boolean =
    hasMethodReferencingString("ContentResolverWrapper") &&
        (
            hasMethodReferencingString("cannot query without read permission: %s") ||
                methods.any {
                    it.callsAndroidFrameworkMethod("Landroid/content/Context;", "getContentResolver")
                }
            )

internal object ContentResolverWrapperInitFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
    custom = { method, classDef ->
        method.name == "<init>" && classDef.isContentResolverWrapperClass()
    },
)

internal object ContentResolverWrapperReadPermissionFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PRIVATE, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf("Landroid/net/Uri;"),
    custom = { method, classDef ->
        classDef.isContentResolverWrapperClass() &&
            !method.referencesString("android.permission.WRITE_EXTERNAL_STORAGE")
    },
)

internal object HomeActivityOnStartFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/apps/photos/home/HomeActivity;",
    name = "onStart",
    returnType = "V",
    parameters = emptyList(),
)

internal object HomeActivityOnResumeFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/apps/photos/home/HomeActivity;",
    name = "onResume",
    returnType = "V",
    parameters = emptyList(),
)

// ==================== 200MB Limit Bypass Helpers ====================

internal fun isEligible200MbSizeLimitClass(classType: String): Boolean =
    SIZE_LIMIT_EXCLUDED_CLASS_PREFIXES.none { classType.startsWith(it) }

internal fun find200MbWideLiteralIndices(method: Method): List<Pair<Int, Int>> {
    val instructions = method.implementation?.instructions ?: return emptyList()
    var hasSizeContextOpcode = false
    var matches: MutableList<Pair<Int, Int>>? = null
    var index = 0
    for (insn in instructions) {
        val op = insn.opcode
        if (!hasSizeContextOpcode &&
            (op == Opcode.CMP_LONG || op == Opcode.RETURN_WIDE || op == Opcode.SPUT_WIDE || op == Opcode.IPUT_WIDE)
        ) {
            hasSizeContextOpcode = true
        }
        if ((op == Opcode.CONST_WIDE || op == Opcode.CONST_WIDE_32) &&
            (insn as? WideLiteralInstruction)?.wideLiteral == LEGACY_200MB_LIMIT_BYTES
        ) {
            val reg = (insn as? OneRegisterInstruction)?.registerA
            if (reg != null) {
                if (matches == null) matches = ArrayList(2)
                matches.add(index to reg)
            }
        }
        index++
    }
    return if (hasSizeContextOpcode && matches != null) matches else emptyList()
}

internal fun apply200MbBypassToMutableMethod(method: MutableMethod): Int {
    val matches = find200MbWideLiteralIndices(method)
    if (matches.isEmpty() || method.instructionsOrNull == null) return 0
    for ((index, registerA) in matches) {
        method.replaceInstruction(
            index,
            BuilderInstruction51l(Opcode.CONST_WIDE, registerA, RAISED_BACKUP_LIMIT_BYTES),
        )
    }
    return matches.size
}
