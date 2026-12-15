/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.newx.misc.videoplayer

import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAllOrNull
import app.crimera.patches.newx.misc.extension.newXExtensionPatch
import app.crimera.patches.newx.misc.featureflags.featureFlagPatch
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXSettings
import app.crimera.patches.newx.settings.newXSettingsPatch
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.Constants.EXTENSION_PACKAGE
import app.crimera.patches.newx.utils.Constants.FEATURE_SWITCH_STORE_DESCRIPTOR
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.choice
import app.crimera.patches.settings.settingStrings
import app.crimera.patches.settings.singleChoice
import app.crimera.patches.settings.toggle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val PERSISTENT_SETTINGS_SCOPE = "Lcom/x/media/playback/settings/persistent/"
private const val STRING_DESCRIPTOR = "Ljava/lang/String;"
private const val OBJECT_DESCRIPTOR = "Ljava/lang/Object;"
private const val ENUM_DESCRIPTOR = "Ljava/lang/Enum;"
private const val QUALITY_PREF_KEY = "persistent_video_settings_quality"
private const val SPEED_PREF_KEY = "persistent_video_settings_playback_speed"

private const val VIDEO_PLAYER_SETTINGS_DESCRIPTOR =
    "$EXTENSION_PACKAGE/misc/VideoPlayerSettings;"
private const val RESOLVE_DEFAULT_QUALITY_METHOD =
    "$VIDEO_PLAYER_SETTINGS_DESCRIPTOR->resolveDefaultQualityHeight(I)I"
private const val RESOLVE_DEFAULT_SPEED_METHOD =
    "$VIDEO_PLAYER_SETTINGS_DESCRIPTOR->resolveDefaultSpeed($OBJECT_DESCRIPTOR)$OBJECT_DESCRIPTOR"
private const val RESOLVE_BOOLEAN_FLAG_METHOD =
    "$VIDEO_PLAYER_SETTINGS_DESCRIPTOR->resolveBooleanFlag(${STRING_DESCRIPTOR}Z)Z"
private const val RESOLVE_STRING_FLAG_METHOD =
    "$VIDEO_PLAYER_SETTINGS_DESCRIPTOR->resolveStringFlag($STRING_DESCRIPTOR$STRING_DESCRIPTOR)$STRING_DESCRIPTOR"

private object PersistentVideoSettingsInitFingerprint : Fingerprint(
    definingClass = PERSISTENT_SETTINGS_SCOPE,
    name = "<init>",
    returnType = "V",
    filters =
        listOf(
            string(SPEED_PREF_KEY),
            string(QUALITY_PREF_KEY),
        ),
)

private object HookedBooleanFeatureSwitchAccessorFingerprint : Fingerprint(
    definingClass = "Lcom/x/featureswitches/",
    returnType = "Z",
    parameters = listOf(STRING_DESCRIPTOR, "Z"),
    filters =
        listOf(
            methodCall(
                opcode = Opcode.INVOKE_STATIC,
                definingClass = FEATURE_SWITCH_STORE_DESCRIPTOR,
                name = "resolveBoolean",
                parameters = listOf(STRING_DESCRIPTOR, "Z"),
                returnType = "Z",
            ),
        ),
)

private object HookedStringFeatureSwitchAccessorFingerprint : Fingerprint(
    definingClass = "Lcom/x/featureswitches/",
    returnType = STRING_DESCRIPTOR,
    parameters = listOf(STRING_DESCRIPTOR, STRING_DESCRIPTOR),
    filters =
        listOf(
            methodCall(
                opcode = Opcode.INVOKE_STATIC,
                definingClass = FEATURE_SWITCH_STORE_DESCRIPTOR,
                name = "resolveString",
                parameters = listOf(STRING_DESCRIPTOR, STRING_DESCRIPTOR),
                returnType = STRING_DESCRIPTOR,
            ),
        ),
)

private data class QualityHookSite(
    val insertIndex: Int,
    val heightRegister: Int,
)

private data class SpeedHookSite(
    val insertIndex: Int,
    val speedRegister: Int,
    val speedEnumDescriptor: String,
)

@Suppress("unused")
val newXVideoPlayerEnhancementsPatch =
    patch(
        name = "NewX: Video player enhancements",
        description =
            "Adds default video quality and playback speed controls, hold-to-speed-up, resume " +
                "position, HEVC preference, refresh-rate switch blocking, and playback tuning flags.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(newXSettingsPatch, newXExtensionPatch, featureFlagPatch)

        newXSettings {
            category(Categories.POST_ACTIONS_MEDIA) {
                singleChoice(
                    id = "newx.post_actions_media.video_default_quality",
                    strings = settingStrings("piko_newx_video_default_quality"),
                    order = 210,
                    defaultValue = "auto",
                    options =
                        listOf(
                            choice("auto", "piko_newx_video_quality_auto"),
                            choice("480", "piko_newx_video_quality_480p"),
                            choice("720", "piko_newx_video_quality_720p"),
                            choice("1080", "piko_newx_video_quality_1080p"),
                            choice("2160", "piko_newx_video_quality_2160p"),
                        ),
                )
                singleChoice(
                    id = "newx.post_actions_media.video_default_speed",
                    strings = settingStrings("piko_newx_video_default_speed"),
                    order = 212,
                    defaultValue = "default",
                    options =
                        listOf(
                            choice("default", "piko_newx_video_speed_default"),
                            choice("0.5", "piko_newx_video_speed_0_5"),
                            choice("1.0", "piko_newx_video_speed_1_0"),
                            choice("1.25", "piko_newx_video_speed_1_25"),
                            choice("1.5", "piko_newx_video_speed_1_5"),
                            choice("2.0", "piko_newx_video_speed_2_0"),
                            choice("2.5", "piko_newx_video_speed_2_5"),
                            choice("3.0", "piko_newx_video_speed_3_0"),
                        ),
                )
                toggle(
                    id = "newx.post_actions_media.video_hold_speed",
                    strings = settingStrings("piko_newx_video_hold_speed"),
                    order = 214,
                    defaultValue = true,
                )
                toggle(
                    id = "newx.post_actions_media.video_resume_position",
                    strings = settingStrings("piko_newx_video_resume_position"),
                    order = 216,
                    defaultValue = true,
                )
                toggle(
                    id = "newx.post_actions_media.video_prefer_hevc",
                    strings = settingStrings("piko_newx_video_prefer_hevc"),
                    order = 218,
                    defaultValue = false,
                )
                toggle(
                    id = "newx.post_actions_media.video_disable_fps_switch",
                    strings = settingStrings("piko_newx_video_disable_fps_switch"),
                    order = 220,
                    defaultValue = false,
                )
                toggle(
                    id = "newx.post_actions_media.video_disable_abr_cap",
                    strings = settingStrings("piko_newx_video_disable_abr_cap"),
                    order = 222,
                    defaultValue = false,
                )
                toggle(
                    id = "newx.post_actions_media.video_suppress_autoplay_scroll",
                    strings = settingStrings("piko_newx_video_suppress_autoplay_scroll"),
                    order = 224,
                    defaultValue = false,
                )
                toggle(
                    id = "newx.post_actions_media.video_hide_short_countdown",
                    strings = settingStrings("piko_newx_video_hide_short_countdown"),
                    order = 226,
                    defaultValue = false,
                )
            }
        }

        execute {
            val initMethod =
                requireExactlyOne(
                    "NewX persistent video settings constructor",
                    PersistentVideoSettingsInitFingerprint.scopedMatchAllOrNull().orEmpty(),
                ).method

            val instructions = initMethod.instructions

            // Resolve the quality pref read site: getInt("persistent_video_settings_quality", 0) -> move-result vQ
            val qualityKeyIndex =
                requireExactlyOne(
                    "NewX persistent_video_settings_quality key load in $initMethod",
                    instructions.indices.filter { index ->
                        val instruction = instructions[index]
                        instruction.opcode in setOf(Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO) &&
                            instruction.getReference<StringReference>()?.string == QUALITY_PREF_KEY
                    },
                )
            val qualityGetIntIndex =
                requireExactlyOne(
                    "NewX persistent_video_settings_quality getInt call in $initMethod",
                    ((qualityKeyIndex + 1)..minOf(qualityKeyIndex + 6, instructions.lastIndex - 1))
                        .filter { index ->
                            val call = instructions[index]
                            val next = instructions[index + 1]
                            call.opcode in setOf(Opcode.INVOKE_INTERFACE, Opcode.INVOKE_INTERFACE_RANGE) &&
                                next.opcode == Opcode.MOVE_RESULT &&
                                call.getReference<MethodReference>()?.let { ref ->
                                    ref.name == "getInt" &&
                                        ref.returnType == "I" &&
                                        ref.parameterTypes.map(CharSequence::toString) ==
                                        listOf(STRING_DESCRIPTOR, "I")
                                } == true
                        },
                )
            val qualityMoveResultIndex = qualityGetIntIndex + 1
            val qualityRegister =
                (instructions[qualityMoveResultIndex] as? OneRegisterInstruction)?.registerA
                    ?: throw PatchException(
                        "NewX quality move-result at $qualityMoveResultIndex has no register in $initMethod",
                    )
            val qualitySite =
                QualityHookSite(
                    insertIndex = qualityMoveResultIndex + 1,
                    heightRegister = qualityRegister,
                )

            // Resolve the PersistentVideoSettings constructor call to intercept the playbackSpeed enum argument.
            val stateConstructorCandidates =
                buildList {
                    instructions.indices.forEach { index ->
                        val instruction = instructions[index]
                        if (instruction.opcode !in setOf(Opcode.INVOKE_DIRECT, Opcode.INVOKE_DIRECT_RANGE)) {
                            return@forEach
                        }
                        val callee = instruction.getReference<MethodReference>() ?: return@forEach
                        if (callee.name != "<init>" ||
                            !callee.definingClass.startsWith(PERSISTENT_SETTINGS_SCOPE)
                        ) {
                            return@forEach
                        }
                        val paramTypes = callee.parameterTypes.map(CharSequence::toString)
                        val enumParamIndices =
                            paramTypes.indices.filter { paramIndex ->
                                val descriptor = paramTypes[paramIndex]
                                descriptor.startsWith(PERSISTENT_SETTINGS_SCOPE) &&
                                    classDefByOrNull(descriptor)?.superclass == ENUM_DESCRIPTOR
                            }
                        if (enumParamIndices.size == 2) {
                            val speedEnumType =
                                requireExactlyOne(
                                    "NewX playback speed enum type in $callee",
                                    enumParamIndices.map { paramTypes[it] }.distinct(),
                                )
                            val playbackSpeedParamIndex = enumParamIndices.min()
                            val registerOffset =
                                1 +
                                    paramTypes.take(playbackSpeedParamIndex).sumOf { type ->
                                        if (type == "J" || type == "D") 2 else 1
                                    }
                            val usedRegisters = instruction.registersUsed
                            if (registerOffset !in usedRegisters.indices) {
                                throw PatchException(
                                    "NewX playback speed register slot $registerOffset out of bounds in $callee",
                                )
                            }
                            add(
                                SpeedHookSite(
                                    insertIndex = index,
                                    speedRegister = usedRegisters[registerOffset],
                                    speedEnumDescriptor = speedEnumType,
                                ),
                            )
                        }
                    }
                }
            val speedSite =
                requireExactlyOne(
                    "NewX PersistentVideoSettings constructor call in $initMethod",
                    stateConstructorCandidates,
                )

            // Apply both hooks in descending instruction-index order so earlier indices stay valid.
            if (speedSite.insertIndex > qualitySite.insertIndex) {
                initMethod.insertSpeedHook(speedSite)
                initMethod.insertQualityHook(qualitySite)
            } else {
                initMethod.insertQualityHook(qualitySite)
                initMethod.insertSpeedHook(speedSite)
            }

            // Hook FeatureFlagPatch's boolean accessors for video player toggles.
            val booleanAccessors =
                HookedBooleanFeatureSwitchAccessorFingerprint.scopedMatchAllOrNull().orEmpty()
            if (booleanAccessors.isEmpty()) {
                throw PatchException(
                    "Expected at least one hooked NewX boolean feature-switch accessor",
                )
            }
            booleanAccessors.forEach { match ->
                val accessorMethod = match.method
                val callIndices =
                    accessorMethod.instructions.indices
                        .filter { index ->
                            val instruction = accessorMethod.instructions[index]
                            instruction.opcode == Opcode.INVOKE_STATIC &&
                                instruction.getReference<MethodReference>()?.let { ref ->
                                    ref.definingClass == FEATURE_SWITCH_STORE_DESCRIPTOR &&
                                        ref.name == "resolveBoolean" &&
                                        ref.returnType == "Z" &&
                                        ref.parameterTypes.map(CharSequence::toString) ==
                                        listOf(STRING_DESCRIPTOR, "Z")
                                } == true
                        }
                        .asReversed()
                if (callIndices.isEmpty()) {
                    throw PatchException(
                        "No FeatureSwitchStore.resolveBoolean calls found in $accessorMethod",
                    )
                }
                callIndices.forEach { callIndex ->
                    val call =
                        accessorMethod.instructions[callIndex] as? FiveRegisterInstruction
                            ?: throw PatchException(
                                "Unexpected FeatureSwitchStore.resolveBoolean invoke format at " +
                                    "$callIndex in $accessorMethod",
                            )
                    val keyRegister = call.registerC
                    val valueRegister = call.registerD
                    accessorMethod.insertHook(
                        index = callIndex,
                        relocateBranchTargets = true,
                    ) {
                        invokeStatic(
                            methodReference(RESOLVE_BOOLEAN_FLAG_METHOD),
                            keyRegister,
                            valueRegister,
                        )
                        moveResult(valueRegister, "Z")
                    }
                }
            }

            // Hook FeatureFlagPatch's string accessors for xlite_video_playback_speed_reset_variant.
            val stringAccessors =
                HookedStringFeatureSwitchAccessorFingerprint.scopedMatchAllOrNull().orEmpty()
            if (stringAccessors.isEmpty()) {
                throw PatchException(
                    "Expected at least one hooked NewX string feature-switch accessor",
                )
            }
            stringAccessors.forEach { match ->
                val accessorMethod = match.method
                val callIndices =
                    accessorMethod.instructions.indices
                        .filter { index ->
                            val instruction = accessorMethod.instructions[index]
                            instruction.opcode == Opcode.INVOKE_STATIC &&
                                instruction.getReference<MethodReference>()?.let { ref ->
                                    ref.definingClass == FEATURE_SWITCH_STORE_DESCRIPTOR &&
                                        ref.name == "resolveString" &&
                                        ref.returnType == STRING_DESCRIPTOR &&
                                        ref.parameterTypes.map(CharSequence::toString) ==
                                        listOf(STRING_DESCRIPTOR, STRING_DESCRIPTOR)
                                } == true
                        }
                        .asReversed()
                if (callIndices.isEmpty()) {
                    throw PatchException(
                        "No FeatureSwitchStore.resolveString calls found in $accessorMethod",
                    )
                }
                callIndices.forEach { callIndex ->
                    val call =
                        accessorMethod.instructions[callIndex] as? FiveRegisterInstruction
                            ?: throw PatchException(
                                "Unexpected FeatureSwitchStore.resolveString invoke format at " +
                                    "$callIndex in $accessorMethod",
                            )
                    val keyRegister = call.registerC
                    val valueRegister = call.registerD
                    if (keyRegister == valueRegister) {
                        throw PatchException(
                            "FeatureSwitchStore.resolveString aliases key and value register v$keyRegister " +
                                "at $callIndex in $accessorMethod",
                        )
                    }
                    accessorMethod.insertHook(
                        index = callIndex,
                        relocateBranchTargets = true,
                    ) {
                        invokeStatic(
                            methodReference(RESOLVE_STRING_FLAG_METHOD),
                            keyRegister,
                            valueRegister,
                        )
                        moveResult(valueRegister, STRING_DESCRIPTOR)
                    }
                }
            }
        }
    }

private fun app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.insertQualityHook(
    site: QualityHookSite,
) {
    insertHook(
        index = site.insertIndex,
        relocateBranchTargets = false,
    ) {
        invokeStatic(methodReference(RESOLVE_DEFAULT_QUALITY_METHOD), site.heightRegister)
        moveResult(site.heightRegister, "I")
    }
}

private fun app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.insertSpeedHook(
    site: SpeedHookSite,
) {
    insertHook(
        index = site.insertIndex,
        relocateBranchTargets = true,
    ) {
        invokeStatic(methodReference(RESOLVE_DEFAULT_SPEED_METHOD), site.speedRegister)
        moveResult(site.speedRegister, OBJECT_DESCRIPTOR)
        checkCast(site.speedRegister, site.speedEnumDescriptor)
    }
}
