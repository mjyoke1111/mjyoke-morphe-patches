package app.crimera.patches.newx.misc.exploretabs

import app.crimera.bytecode.Target
import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.parameterDescriptors
import app.crimera.patches.common.requireAtMostOne
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAll
import app.crimera.patches.newx.misc.extension.newXExtensionPatch
import app.crimera.patches.newx.models.fieldForToStringLabel
import app.crimera.patches.newx.models.requirePublicFields
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXMultiChoice
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.Constants.EXTENSION_PACKAGE
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.choice
import app.crimera.patches.settings.settingStrings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.toInstruction
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MethodImplementationBuilder
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val OBJECT_DESCRIPTOR = "Ljava/lang/Object;"
private const val OBJECT_ARRAY_DESCRIPTOR = "[Ljava/lang/Object;"
private const val STRING_DESCRIPTOR = "Ljava/lang/String;"
private const val LIST_DESCRIPTOR = "Ljava/util/List;"
private const val ARRAY_LIST_DESCRIPTOR = "Ljava/util/ArrayList;"
private const val URP_REPO_SCOPE = "Lcom/x/repositories/urp/"
private const val NOTIFICATIONS_TAB_SCOPE = "Lcom/x/notifications/tab/"

private const val EXPLORE_TAB_FILTER_DESCRIPTOR = "$EXTENSION_PACKAGE/misc/ExploreTabFilter;"
private const val FILTER_EXPLORE_TABS_DESCRIPTOR =
    "$EXPLORE_TAB_FILTER_DESCRIPTOR->filterExploreTabs($LIST_DESCRIPTOR)$LIST_DESCRIPTOR"
private const val FILTER_NOTIFICATION_ARRAY_DESCRIPTOR =
    "$EXPLORE_TAB_FILTER_DESCRIPTOR->filterNotificationTabArray($OBJECT_ARRAY_DESCRIPTOR)$OBJECT_ARRAY_DESCRIPTOR"
private const val OBJECT_TO_STRING_DESCRIPTOR = "$OBJECT_DESCRIPTOR->toString()$STRING_DESCRIPTOR"

private val ARRAY_CREATOR_OPCODES = setOf(Opcode.FILLED_NEW_ARRAY, Opcode.FILLED_NEW_ARRAY_RANGE)

private object UrpTimelineToStringFingerprint : Fingerprint(
    definingClass = URP_REPO_SCOPE,
    name = "toString",
    returnType = STRING_DESCRIPTOR,
    parameters = emptyList(),
    filters = listOf(string("UrpTimeline(title=")),
)

private object NotificationTabToStringFingerprint : Fingerprint(
    definingClass = NOTIFICATIONS_TAB_SCOPE,
    name = "toString",
    returnType = STRING_DESCRIPTOR,
    parameters = emptyList(),
    filters = listOf(string("Tab(notificationTabType=")),
)

@Suppress("unused")
val customizeNewXExploreAndNotificationTabsPatch =
    patch(
        name = "NewX: Customize Explore & Notification tabs",
        description = "Lets you hide selected tabs in Explore and Notifications while always keeping at least one tab.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(newXExtensionPatch)

        newXMultiChoice(
            id = "newx.navigation.hidden_explore_tabs",
            category = Categories.NAVIGATION,
            strings = settingStrings("piko_newx_hidden_explore_tabs"),
            order = 220,
            defaultValue = emptySet(),
            rebootApp = false,
            options =
                listOf(
                    choice("for_you", "piko_newx_explore_tab_for_you"),
                    choice("trending", "piko_newx_explore_tab_trending"),
                    choice("news", "piko_newx_explore_tab_news"),
                    choice("sports", "piko_newx_explore_tab_sports"),
                    choice("entertainment", "piko_newx_explore_tab_entertainment"),
                ),
        )

        newXMultiChoice(
            id = "newx.navigation.hidden_notification_tabs",
            category = Categories.NAVIGATION,
            strings = settingStrings("piko_newx_hidden_notification_tabs"),
            order = 225,
            defaultValue = emptySet(),
            rebootApp = true,
            options =
                listOf(
                    choice("All", "piko_newx_notification_tab_all"),
                    choice("Verified", "piko_newx_notification_tab_verified"),
                    choice("Mentions", "piko_newx_notification_tab_mentions"),
                    choice("Priority", "piko_newx_notification_tab_priority"),
                ),
        )

        execute {
            val filterClass = mutableClassDefBy(EXPLORE_TAB_FILTER_DESCRIPTOR)
            patchExploreTabs(filterClass)
            patchNotificationTabs(filterClass)
        }
    }

private fun patchExploreTabs(filterClass: MutableClass) {
    val urpTimelineMatch =
        requireExactlyOne(
            "NewX UrpTimeline toString()",
            UrpTimelineToStringFingerprint.scopedMatchAll(),
        )
    val urpTimelineDescriptor = urpTimelineMatch.originalClassDef.type
    val titleField = resolveUrpTimelineTitleField(urpTimelineMatch.originalMethod, urpTimelineDescriptor)
    val scribeConfigField = urpTimelineMatch.originalMethod.fieldForToStringLabel(", scribeConfig=")

    mutableClassDefBy(urpTimelineDescriptor).requirePublicFields(listOf(titleField, scribeConfigField))
    patchStringFieldBridge(filterClass, "urpTimelineTitleOf", titleField, invokeToString = false)
    patchStringFieldBridge(filterClass, "urpTimelineScribeOf", scribeConfigField, invokeToString = true)

    val urpParserMatch =
        requireExactlyOne(
            "NewX URP segmented timeline list parser",
            Fingerprint(
                definingClass = URP_REPO_SCOPE,
                returnType = LIST_DESCRIPTOR,
                custom = { method, _ ->
                    val insns = method.implementation?.instructions ?: return@Fingerprint false
                    var constructsUrpTimeline = false
                    var addsToArrayList = false
                    for (insn in insns) {
                        if (insn.opcode == Opcode.NEW_INSTANCE &&
                            insn.getReference<TypeReference>()?.type == urpTimelineDescriptor
                        ) {
                            constructsUrpTimeline = true
                        } else if (insn.opcode == Opcode.INVOKE_VIRTUAL || insn.opcode == Opcode.INVOKE_VIRTUAL_RANGE) {
                            val ref = insn.getReference<MethodReference>()
                            if (ref != null &&
                                ref.definingClass == ARRAY_LIST_DESCRIPTOR &&
                                ref.name == "add"
                            ) {
                                addsToArrayList = true
                            }
                        }
                    }
                    constructsUrpTimeline && addsToArrayList
                },
            ).scopedMatchAll(),
        )
    val parserMethod = urpParserMatch.method
    val returnIndices =
        parserMethod.instructions.indices.filter { index ->
            parserMethod.getInstruction(index).opcode == Opcode.RETURN_OBJECT
        }
    if (returnIndices.isEmpty()) {
        throw PatchException("No return-object found in NewX URP parser $parserMethod")
    }

    // Hook every return-object in reverse order so earlier indices stay valid; ExploreTabFilter
    // short-circuits in O(1) for null/empty/single-element lists.
    returnIndices.asReversed().forEach { returnIndex ->
        val returnInstruction = parserMethod.getInstruction<OneRegisterInstruction>(returnIndex)
        val returnReg = returnInstruction.registerA
        parserMethod.insertHook(
            index = returnIndex,
            excludedRegisters = listOf(returnReg),
            relocateBranchTargets = true,
        ) {
            invokeStatic(methodReference(FILTER_EXPLORE_TABS_DESCRIPTOR), returnReg)
            moveResult(returnReg, LIST_DESCRIPTOR)
        }
    }
}

/**
 * Resolves `UrpTimeline.title` from `UrpTimeline.toString()`.
 *
 * R8 outlines the first prefix+fields concatenation into a 5-String helper call
 * `helper("UrpTimeline(title=", this.title, ", timelineId=", this.timelineId, ...)`, so standard
 * `StringBuilder.append` tracing is supplemented with the first `String` field read after the
 * `"UrpTimeline(title="` literal.
 */
private fun resolveUrpTimelineTitleField(
    toStringMethod: Method,
    ownerDescriptor: String,
): FieldReference {
    val insns =
        toStringMethod.implementation?.instructions?.toList()
            ?: throw PatchException("UrpTimeline.toString() has no implementation")
    val prefixIndex =
        requireExactlyOne(
            "UrpTimeline(title= literal in $toStringMethod",
            insns.indices.filter { idx ->
                val insn = insns[idx]
                (insn.opcode == Opcode.CONST_STRING || insn.opcode == Opcode.CONST_STRING_JUMBO) &&
                    insn.getReference<StringReference>()?.string == "UrpTimeline(title="
            },
        )
    val prefixReg = (insns[prefixIndex] as OneRegisterInstruction).registerA

    // Check R8's outlined 5-String StringBuilder factory call: helper("UrpTimeline(title=", title, ...).
    val outlinedCalls =
        insns.indices.filter { idx ->
            if (idx <= prefixIndex) return@filter false
            val insn = insns[idx]
            if (insn.opcode != Opcode.INVOKE_STATIC && insn.opcode != Opcode.INVOKE_STATIC_RANGE) {
                return@filter false
            }
            val ref = insn.getReference<MethodReference>() ?: return@filter false
            val params = ref.parameterTypes.map(CharSequence::toString)
            if (params.size < 2 || params[0] != STRING_DESCRIPTOR || params[1] != STRING_DESCRIPTOR) {
                return@filter false
            }
            val arg0 =
                when (insn) {
                    is FiveRegisterInstruction -> insn.registerC
                    is RegisterRangeInstruction -> insn.startRegister
                    else -> return@filter false
                }
            arg0 == prefixReg
        }
    val outlinedCallIndex =
        requireAtMostOne(
            "outlined UrpTimeline(title= concat call in $toStringMethod",
            outlinedCalls,
        )
    if (outlinedCallIndex != null) {
        val callInsn = insns[outlinedCallIndex]
        val titleReg =
            when (callInsn) {
                is FiveRegisterInstruction -> callInsn.registerD
                is RegisterRangeInstruction -> callInsn.startRegister + 1
                else -> throw PatchException("Unexpected outlined concat instruction in $toStringMethod")
            }
        val titleField =
            requireExactlyOne(
                "UrpTimeline.title field read into v$titleReg in $toStringMethod",
                insns.indices.filter { idx ->
                    if (idx >= outlinedCallIndex) return@filter false
                    val insn = insns[idx]
                    if (insn.opcode != Opcode.IGET_OBJECT) return@filter false
                    val twoReg = insn as TwoRegisterInstruction
                    val field = insn.getReference<FieldReference>() ?: return@filter false
                    twoReg.registerA == titleReg &&
                        field.definingClass == ownerDescriptor &&
                        field.type == STRING_DESCRIPTOR
                },
            ).let { insns[it].getReference<FieldReference>()!! }
        return titleField
    }
    // Non-outlined fallback: standard StringBuilder.append chain.
    return toStringMethod.fieldForToStringLabel("UrpTimeline(title=")
}

private fun patchNotificationTabs(filterClass: MutableClass) {
    val tabModelMatch =
        requireExactlyOne(
            "NewX Notification Tab model toString()",
            NotificationTabToStringFingerprint.scopedMatchAll(),
        )
    val tabModelDescriptor = tabModelMatch.originalClassDef.type
    val tabTypeField =
        tabModelMatch.originalMethod.fieldForToStringLabel(
            "Tab(notificationTabType=",
        )
    mutableClassDefBy(tabModelDescriptor).requirePublicFields(listOf(tabTypeField))
    patchStringFieldBridge(filterClass, "notificationTabIdOf", tabTypeField, invokeToString = true)

    val tabArrayDescriptor = "[$tabModelDescriptor"
    val creatorMatches =
        Fingerprint(
            custom = { method, _ ->
                val insns = method.implementation?.instructions ?: return@Fingerprint false
                insns.any { insn ->
                    insn.opcode in ARRAY_CREATOR_OPCODES &&
                        insn.getReference<TypeReference>()?.type == tabArrayDescriptor
                }
            },
        ).scopedMatchAll()
    if (creatorMatches.isEmpty()) {
        throw PatchException("Expected at least one NewX Notification tab array creator for $tabArrayDescriptor")
    }

    creatorMatches.forEach { creatorMatch ->
        val method = creatorMatch.method
        val arrayMoveSites =
            buildList {
                for (index in method.instructions.indices) {
                    val insn = method.getInstruction(index)
                    if (insn.opcode !in ARRAY_CREATOR_OPCODES) continue
                    if (insn.getReference<TypeReference>()?.type != tabArrayDescriptor) continue
                    val moveIndex = index + 1
                    val moveInsn = method.getInstruction<OneRegisterInstruction>(moveIndex)
                    if (moveInsn.opcode != Opcode.MOVE_RESULT_OBJECT) {
                        throw PatchException(
                            "Expected move-result-object after filled-new-array at $index in $method",
                        )
                    }
                    add((index + 2) to moveInsn.registerA)
                }
            }
        if (arrayMoveSites.isEmpty()) {
            throw PatchException("Expected Notification tab filled-new-array sites in $method")
        }

        // Insert in reverse index order so earlier instruction indices remain accurate.
        arrayMoveSites.asReversed().forEach { (insertionIndex, arrayReg) ->
            method.insertHook(
                index = insertionIndex,
                excludedRegisters = listOf(arrayReg),
                relocateBranchTargets = false,
            ) {
                invokeStatic(methodReference(FILTER_NOTIFICATION_ARRAY_DESCRIPTOR), arrayReg)
                moveResult(arrayReg, OBJECT_ARRAY_DESCRIPTOR)
                checkCast(arrayReg, tabArrayDescriptor)
            }
        }
    }
}

private fun patchStringFieldBridge(
    owner: MutableClass,
    name: String,
    field: FieldReference,
    invokeToString: Boolean,
) {
    val placeholder =
        requireExactlyOne(
            "NewX ExploreTabFilter.$name placeholder",
            owner.methods.filter { method ->
                method.name == name &&
                    method.parameterDescriptors() == listOf(OBJECT_DESCRIPTOR) &&
                    method.returnType == STRING_DESCRIPTOR
            },
        )
    val implementation =
        MethodImplementationBuilder(3).apply {
            addInstruction("return-void".toInstruction())
        }.methodImplementation
    val bridge =
        MutableMethod(
            ImmutableMethod(
                owner.type,
                name,
                listOf(ImmutableMethodParameter(OBJECT_DESCRIPTOR, emptySet(), null)),
                STRING_DESCRIPTOR,
                AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                emptySet(),
                emptySet(),
                implementation,
            ),
        )
    val bridgeImpl =
        bridge.implementation
            ?: throw PatchException("NewX ExploreTabFilter.$name bridge has no implementation")
    bridgeImpl.removeInstruction(bridgeImpl.instructions.lastIndex)

    val objParam = bridge.p0Register
    bridge.insertHook(index = 0, relocateBranchTargets = false) {
        constInt(0, 0)
        ifEqz(objParam, Target.Local("ret_null"))
        move(1, objParam, OBJECT_DESCRIPTOR)
        checkCast(1, field.definingClass)
        iget(1, 1, field)
        ifEqz(1, Target.Local("ret_null"))
        if (invokeToString) {
            invokeVirtual(methodReference(OBJECT_TO_STRING_DESCRIPTOR), 1)
            moveResult(0, STRING_DESCRIPTOR)
        } else {
            move(0, 1, STRING_DESCRIPTOR)
        }
        label("ret_null")
        returnObject(0)
    }

    owner.methods.remove(placeholder)
    owner.methods.add(bridge)
}
