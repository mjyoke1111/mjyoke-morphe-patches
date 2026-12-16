package app.morphe.patches.googlephotos.misc.usbscanner

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructionsOrNull
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.booleanOption
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.stringOption
import app.morphe.patches.googlephotos.misc.extension.sharedExtensionPatch
import app.morphe.patches.googlephotos.misc.flags.settingsPatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.util.returnEarly
import app.morphe.util.setExtensionIsPatchIncluded
import app.morphe.util.stringConstantOrNull
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import org.w3c.dom.Element
import java.util.logging.Logger

private const val EXTENSION_PREFIX = "Lapp/morphe/extension/"
private const val CONFIG_CLASS = "Lapp/morphe/extension/gphotos/usbscanner/UsbScannerConfig;"
private const val BRIDGE_CLASS = "Lapp/morphe/extension/gphotos/usbscanner/UsbMediaStoreBridge;"
private const val ACTIVITY_CLASS_NAME = "app.morphe.extension.gphotos.usbscanner.UsbScannerActivity"
private const val CONTENT_RESOLVER_CLASS = "Landroid/content/ContentResolver;"

private val PATCH_LOGGER = Logger.getLogger("UsbMediaScannerPatch")

private val INTERCEPTED_RESOLVER_SIGNATURES = setOf(
    "query(Landroid/net/Uri;[Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;Ljava/lang/String;)Landroid/database/Cursor;",
    "query(Landroid/net/Uri;[Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;Ljava/lang/String;Landroid/os/CancellationSignal;)Landroid/database/Cursor;",
    "query(Landroid/net/Uri;[Ljava/lang/String;Landroid/os/Bundle;Landroid/os/CancellationSignal;)Landroid/database/Cursor;",
    "openInputStream(Landroid/net/Uri;)Ljava/io/InputStream;",
    "openFileDescriptor(Landroid/net/Uri;Ljava/lang/String;)Landroid/os/ParcelFileDescriptor;",
    "openFileDescriptor(Landroid/net/Uri;Ljava/lang/String;Landroid/os/CancellationSignal;)Landroid/os/ParcelFileDescriptor;",
    "openAssetFileDescriptor(Landroid/net/Uri;Ljava/lang/String;)Landroid/content/res/AssetFileDescriptor;",
    "openAssetFileDescriptor(Landroid/net/Uri;Ljava/lang/String;Landroid/os/CancellationSignal;)Landroid/content/res/AssetFileDescriptor;",
    "openTypedAssetFileDescriptor(Landroid/net/Uri;Ljava/lang/String;Landroid/os/Bundle;)Landroid/content/res/AssetFileDescriptor;",
    "openTypedAssetFileDescriptor(Landroid/net/Uri;Ljava/lang/String;Landroid/os/Bundle;Landroid/os/CancellationSignal;)Landroid/content/res/AssetFileDescriptor;",
    "getType(Landroid/net/Uri;)Ljava/lang/String;",
)

private val usbScannerResourcePatch = patch {
    execute {
        document("AndroidManifest.xml").use { document ->
            val manifestNode = document.getElementsByTagName("manifest").item(0) as? Element
                ?: return@use

            // 1. Ensure MANAGE_EXTERNAL_STORAGE permission is declared
            val permissions = document.getElementsByTagName("uses-permission")
            val hasManageAllFiles = (0 until permissions.length)
                .mapNotNull { permissions.item(it) as? Element }
                .any { it.getAttribute("android:name") == "android.permission.MANAGE_EXTERNAL_STORAGE" }
            if (!hasManageAllFiles) {
                manifestNode.appendChild(
                    document.createElement("uses-permission").apply {
                        setAttribute("android:name", "android.permission.MANAGE_EXTERNAL_STORAGE")
                    },
                )
            }

            // 2. Register UsbScannerActivity inside <application>
            val appNode = document.getElementsByTagName("application").item(0) as? Element
                ?: return@use
            val activities = appNode.getElementsByTagName("activity")
            val hasActivity = (0 until activities.length)
                .mapNotNull { activities.item(it) as? Element }
                .any { it.getAttribute("android:name") == ACTIVITY_CLASS_NAME }
            if (!hasActivity) {
                appNode.appendChild(
                    document.createElement("activity").apply {
                        setAttribute("android:name", ACTIVITY_CLASS_NAME)
                        setAttribute("android:exported", "false")
                        setAttribute("android:label", "USB & External Storage")
                        setAttribute("android:theme", "@android:style/Theme.DeviceDefault.NoActionBar")
                    },
                )
            }
        }
    }
}

@Suppress("unused")
val usbMediaScannerPatch = patch(
    name = "External storage & USB media scanner",
    description = "High-speed 2-phase USB pendrive & external storage media scanner for Google Photos " +
        "with built-in SAF folder picker UI in Photos Settings, instant replug restore, " +
        "passthrough zero-overhead default mode, LRU SAF cache, and >200MB video support.",
    default = true,
) {
    compatibleWith(AppCompatibilities.GOOGLE_PHOTOS)
    dependsOn(
        sharedExtensionPatch,
        settingsPatch,
        usbScannerResourcePatch,
    )

    val bypass200MbLimitOption = booleanOption(
        key = "bypass200MbLimit",
        default = true,
        title = "Bypass 200MB backup file size limit",
        description = "Raises scanner max file size to 10 GiB and replaces hardcoded 200 MiB (209715200L) DEX constants if present.",
    )

    val alwaysMirrorOption = booleanOption(
        key = "alwaysMirrorMediaStore",
        default = false,
        title = "Always mirror native MediaStore",
        description = "Off (recommended): zero-overhead passthrough until a USB/SAF/custom folder is added. On: always mirror MediaStore (for broken OS MediaStore devices).",
    )

    val customScanRootsOption = stringOption(
        key = "customScanRoots",
        default = "",
        title = "Custom scan folders (optional)",
        description = "Semicolon- or newline-separated absolute directory paths to scan directly (e.g., /storage/usb0/DVR).",
    )

    execute {
        val bypass200Mb = bypass200MbLimitOption.value != false
        val alwaysMirror = alwaysMirrorOption.value == true
        val customRoots = customScanRootsOption.value.orEmpty().trim()

        setExtensionIsPatchIncluded(CONFIG_CLASS)

        // 0. Bind patch options into UsbScannerConfig
        val configMutable = mutableClassDefBy(CONFIG_CLASS)
        if (!bypass200Mb) {
            configMutable.methods.firstOrNull { it.name == "isBypass200MbLimitDefault" }?.returnEarly(false)
        }
        if (alwaysMirror) {
            configMutable.methods.firstOrNull { it.name == "isAlwaysMirrorDefault" }?.returnEarly(true)
        }
        if (customRoots.isNotEmpty()) {
            val escaped = customRoots
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "")
            configMutable.methods.firstOrNull { it.name == "getPatchConfiguredRoots" }?.addInstructions(
                0,
                """
                    const-string v0, "$escaped"
                    return-object v0
                """.trimIndent(),
            )
        }

        // 1. Hook ContentResolverWrapper.<init>(Context)V
        val wrapperInitMethod = ContentResolverWrapperInitFingerprint.method
        wrapperInitMethod.addInstruction(
            0,
            "invoke-static/range { p1 .. p1 }, $BRIDGE_CLASS->init(Landroid/content/Context;)V",
        )

        // 2. Hook HomeActivity.onStart()V (fallback onResume)
        val lifecycleMethod = HomeActivityOnStartFingerprint.methodOrNull
            ?: HomeActivityOnResumeFingerprint.methodOrNull
        if (lifecycleMethod != null) {
            lifecycleMethod.addInstruction(
                0,
                "invoke-static/range { p0 .. p0 }, $BRIDGE_CLASS->onActivityStarted(Landroid/app/Activity;)V",
            )
        } else {
            PATCH_LOGGER.warning("Optional HomeActivity lifecycle hook skipped")
        }

        // 3. Hook local-media read permission helper resolved from ContentResolverWrapper
        runCatching {
            val readPermGuardMethod = ContentResolverWrapperReadPermissionFingerprint
                .matchOrNull(classDefBy(wrapperInitMethod.definingClass))
                ?.method
                ?: ContentResolverWrapperReadPermissionFingerprint.method
            val permHelperRef = readPermGuardMethod.instructionsOrNull
                ?.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
                ?.firstOrNull { ref ->
                    ref.returnType == "Z" && ref.parameterTypes.toList() == listOf("Landroid/content/Context;")
                }
                ?: throw PatchException("Could not resolve local media permission helper")

            val mutablePermHelper = mutableClassDefBy(permHelperRef.definingClass).methods.firstOrNull {
                it.name == permHelperRef.name &&
                    it.returnType == "Z" &&
                    it.parameterTypes.toList() == listOf("Landroid/content/Context;")
            } ?: throw PatchException("Could not find mutable permission helper ${permHelperRef.definingClass}->${permHelperRef.name}")

            val returnIndices = mutablePermHelper.instructionsOrNull
                ?.mapIndexedNotNull { idx, insn ->
                    if (insn.opcode == Opcode.RETURN) idx to (insn as OneRegisterInstruction).registerA else null
                }
                ?.asReversed()
                .orEmpty()

            for ((returnIndex, resultReg) in returnIndices) {
                mutablePermHelper.addInstructions(
                    returnIndex,
                    """
                        invoke-static/range { v$resultReg .. v$resultReg }, $BRIDGE_CLASS->checkMediaReadPermission(Z)Z
                        move-result v$resultReg
                    """.trimIndent(),
                )
            }

            mutablePermHelper.addInstruction(
                0,
                "invoke-static/range { p0 .. p0 }, $BRIDGE_CLASS->init(Landroid/content/Context;)V",
            )
        }.onFailure { err ->
            PATCH_LOGGER.warning("Optional read-permission helper hook skipped: ${err.message}")
        }

        // Single-pass DEX scan combining Steps 4, 5, 6b, 6c, 6d, and 7 per classDef in exact order.
        var redirectedCallSites = 0
        var patchedDeviceFoldersSql = 0
        var patchedFingerprintScanners = 0
        var patchedFileLengths = 0
        var patchedOnDemandScanners = 0
        var bypassedMethods = 0
        var bypassedInstructions = 0
        val resolveFileLengthRef = ImmutableMethodReference(
            BRIDGE_CLASS,
            "resolveFileLength",
            listOf("Ljava/io/File;"),
            "J",
        )

        classDefForEach { classDef ->
            val classType = classDef.type
            if (classType.startsWith(EXTENSION_PREFIX)) return@classDefForEach
            val check200Mb = bypass200Mb && isEligible200MbSizeLimitClass(classType)

            var hasContentResolverCall = false
            var sqlCandidateCount = 0
            var isFingerprintScannerClass = false
            var isAllPhotosScanClass = false
            var hasRescanString = false
            var has200MbCandidate = false

            for (method in classDef.methods) {
                val insns = method.implementation?.instructions ?: continue
                var hasSizeContext = false
                var has200MbLit = false
                for (insn in insns) {
                    val op = insn.opcode
                    when (op) {
                        Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_VIRTUAL_RANGE -> {
                            val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference
                            if (!hasContentResolverCall && ref != null && ref.isInterceptedContentResolverMethod()) {
                                hasContentResolverCall = true
                            }
                        }
                        Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO -> {
                            val str = insn.stringConstantOrNull() ?: continue
                            if (method.returnType == "Ljava/lang/String;" &&
                                str.contains("AS Bounds") &&
                                str.contains("JOIN local_media LatestItem")
                            ) {
                                sqlCandidateCount++
                            }
                            if (!isFingerprintScannerClass &&
                                (str == "MediaFingerprintScanner" || str == "FingerprintScanner")
                            ) {
                                isFingerprintScannerClass = true
                            }
                            if (!isAllPhotosScanClass &&
                                (str == "AllPhotosScan" || str == "LocalMediaInsert")
                            ) {
                                isAllPhotosScanClass = true
                            }
                            if (!hasRescanString && str == "Rescanning %s because of null fingerprint requested.") {
                                hasRescanString = true
                            }
                        }
                        Opcode.CMP_LONG, Opcode.RETURN_WIDE, Opcode.SPUT_WIDE, Opcode.IPUT_WIDE -> {
                            if (check200Mb) hasSizeContext = true
                        }
                        Opcode.CONST_WIDE, Opcode.CONST_WIDE_32 -> {
                            if (check200Mb && (insn as? WideLiteralInstruction)?.wideLiteral == LEGACY_200MB_LIMIT_BYTES) {
                                has200MbLit = true
                            }
                        }
                        else -> Unit
                    }
                }
                if (hasSizeContext && has200MbLit) has200MbCandidate = true
            }

            if (!hasContentResolverCall &&
                sqlCandidateCount == 0 &&
                !isFingerprintScannerClass &&
                !isAllPhotosScanClass &&
                !hasRescanString &&
                !has200MbCandidate
            ) {
                return@classDefForEach
            }

            val mutableClass by lazy { mutableClassDefBy(classDef) }
            var currentClass: ClassDef = classDef

            // 4. Redirect ContentResolver media calls across Google Photos DEX to UsbMediaStoreBridge
            if (hasContentResolverCall) {
                currentClass = mutableClass
                mutableClass.methods.forEach { method ->
                    val instructions = method.instructionsOrNull?.toList() ?: return@forEach
                    instructions.forEachIndexed { index, instruction ->
                        if (instruction.opcode != Opcode.INVOKE_VIRTUAL &&
                            instruction.opcode != Opcode.INVOKE_VIRTUAL_RANGE
                        ) {
                            return@forEachIndexed
                        }
                        val methodRef = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                            ?: return@forEachIndexed
                        if (!methodRef.isInterceptedContentResolverMethod()) return@forEachIndexed

                        val bridgeRef = ImmutableMethodReference(
                            BRIDGE_CLASS,
                            methodRef.name,
                            listOf(CONTENT_RESOLVER_CLASS) + methodRef.parameterTypes.map { it.toString() },
                            methodRef.returnType,
                        )

                        when (instruction) {
                            is Instruction35c -> {
                                method.replaceInstruction(
                                    index,
                                    BuilderInstruction35c(
                                        Opcode.INVOKE_STATIC,
                                        instruction.registerCount,
                                        instruction.registerC,
                                        instruction.registerD,
                                        instruction.registerE,
                                        instruction.registerF,
                                        instruction.registerG,
                                        bridgeRef,
                                    ),
                                )
                                redirectedCallSites++
                            }
                            is Instruction3rc -> {
                                method.replaceInstruction(
                                    index,
                                    BuilderInstruction3rc(
                                        Opcode.INVOKE_STATIC_RANGE,
                                        instruction.startRegister,
                                        instruction.registerCount,
                                        bridgeRef,
                                    ),
                                )
                                redirectedCallSites++
                            }
                        }
                    }
                }
            }

            // 5. Fix Google Photos' O(N^2) SQLite device-folders query (Bounds JOIN local_media LatestItem -> CROSS JOIN)
            if (sqlCandidateCount > 0) {
                val matchingMethods = currentClass.methods.filter { method ->
                    method.returnType == "Ljava/lang/String;" &&
                        method.implementation?.instructions?.any { insn ->
                            val str = insn.stringConstantOrNull()
                            str != null && str.contains("AS Bounds") && str.contains("JOIN local_media LatestItem")
                        } == true
                }
                if (matchingMethods.isNotEmpty()) {
                    currentClass = mutableClass
                    matchingMethods.forEach { target ->
                        val mutableMethod = mutableClass.methods.firstOrNull {
                            it.name == target.name &&
                                it.returnType == target.returnType &&
                                it.parameterTypes == target.parameterTypes
                        } ?: return@forEach

                        val returnIndices = mutableMethod.instructionsOrNull
                            ?.mapIndexedNotNull { idx, insn ->
                                if (insn.opcode == Opcode.RETURN_OBJECT) idx to (insn as OneRegisterInstruction).registerA else null
                            }
                            ?.asReversed()
                            .orEmpty()

                        for ((retIdx, reg) in returnIndices) {
                            mutableMethod.addInstructions(
                                retIdx,
                                """
                                    invoke-static/range { v$reg .. v$reg }, $BRIDGE_CLASS->optimizeDeviceFoldersSql(Ljava/lang/String;)Ljava/lang/String;
                                    move-result-object v$reg
                                """.trimIndent(),
                            )
                            patchedDeviceFoldersSql++
                        }
                    }
                }
            }

            // 6b. Enable SHA-1 content fingerprinting (dedup_key) for SAF/USB OTG media on Android 11-17.
            if (isFingerprintScannerClass) {
                val targetMethod = currentClass.methods.firstOrNull { method ->
                    method.returnType == "V" &&
                        method.parameterTypes.size == 3 &&
                        method.parameterTypes[0] == "Landroid/net/Uri;" &&
                        method.parameterTypes[2] == "Landroid/content/ContentValues;" &&
                        (
                            method.referencesString("Failed to open input stream for fingerprinting, uri=%s") ||
                                method.referencesString("0-byte file found")
                            )
                }
                if (targetMethod != null) {
                    val mutableMethod = mutableClass.methods.firstOrNull {
                        it.name == targetMethod.name &&
                            it.returnType == targetMethod.returnType &&
                            it.parameterTypes == targetMethod.parameterTypes
                    }
                    val insns = mutableMethod?.instructionsOrNull?.toList()
                    if (mutableMethod != null && insns != null) {
                        val isEmptyIdx = insns.indexOfFirst { insn ->
                            insn.opcode == Opcode.INVOKE_STATIC &&
                                ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.let { ref ->
                                    ref.definingClass == "Landroid/text/TextUtils;" && ref.name == "isEmpty"
                                } == true
                        }
                        if (isEmptyIdx >= 0 && isEmptyIdx + 1 < insns.size) {
                            val isEmptyInsn = insns[isEmptyIdx] as? Instruction35c
                            val moveResInsn = insns[isEmptyIdx + 1]
                            if (isEmptyInsn != null && moveResInsn.opcode == Opcode.MOVE_RESULT) {
                                val pathReg = isEmptyInsn.registerC
                                val tmpReg = (moveResInsn as OneRegisterInstruction).registerA
                                val regCount = mutableMethod.implementation?.registerCount ?: 0
                                if (pathReg < 16 && tmpReg < 16 && tmpReg != pathReg && regCount >= 6) {
                                    currentClass = mutableClass
                                    mutableMethod.addInstructions(
                                        isEmptyIdx,
                                        """
                                            move-object/from16 v$tmpReg, p1
                                            invoke-static {v$tmpReg, v$pathReg}, $BRIDGE_CLASS->resolveFingerprintPath(Landroid/net/Uri;Ljava/lang/String;)Ljava/lang/String;
                                            move-result-object v$pathReg
                                        """.trimIndent(),
                                    )

                                    val returnVoidIndices = mutableMethod.instructionsOrNull
                                        ?.mapIndexedNotNull { idx, insn ->
                                            if (insn.opcode == Opcode.RETURN_VOID) idx else null
                                        }
                                        ?.asReversed()
                                        .orEmpty()
                                    for (retIdx in returnVoidIndices) {
                                        mutableMethod.replaceInstruction(retIdx, "move-object/from16 v0, p1")
                                        mutableMethod.addInstructions(
                                            retIdx + 1,
                                            """
                                                move-object/from16 v1, p3
                                                invoke-static {v0, v1}, $BRIDGE_CLASS->onFingerprintComputed(Landroid/net/Uri;Landroid/content/ContentValues;)V
                                                return-void
                                            """.trimIndent(),
                                        )
                                    }

                                    mutableMethod.addInstructions(
                                        0,
                                        """
                                            move-object/from16 v0, p1
                                            move-object/from16 v1, p3
                                            invoke-static {v0, v1}, $BRIDGE_CLASS->tryPopulateCachedFingerprint(Landroid/net/Uri;Landroid/content/ContentValues;)Z
                                            move-result v0
                                            if-eqz v0, :cond_usb_fp_miss
                                            return-void
                                            :cond_usb_fp_miss
                                            nop
                                        """.trimIndent(),
                                    )
                                    patchedFingerprintScanners++
                                }
                            }
                        }
                    }
                }
            }

            // 6c. Fix local_media.size_bytes = 0 for Android 11-17 USB OTG SAF items in AllPhotosScanConsumer (`baul`).
            if (isAllPhotosScanClass) {
                currentClass = mutableClass
                mutableClass.methods.forEach { method ->
                    val insns = method.instructionsOrNull?.toList() ?: return@forEach
                    insns.forEachIndexed { idx, insn ->
                        if (insn.opcode != Opcode.INVOKE_VIRTUAL && insn.opcode != Opcode.INVOKE_VIRTUAL_RANGE) {
                            return@forEachIndexed
                        }
                        val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference
                            ?: return@forEachIndexed
                        if (ref.definingClass != "Ljava/io/File;" || ref.name != "length" ||
                            ref.parameterTypes.isNotEmpty() || ref.returnType != "J"
                        ) {
                            return@forEachIndexed
                        }
                        when (insn) {
                            is Instruction35c -> {
                                method.replaceInstruction(
                                    idx,
                                    BuilderInstruction35c(
                                        Opcode.INVOKE_STATIC,
                                        insn.registerCount,
                                        insn.registerC,
                                        insn.registerD,
                                        insn.registerE,
                                        insn.registerF,
                                        insn.registerG,
                                        resolveFileLengthRef,
                                    ),
                                )
                                patchedFileLengths++
                            }
                            is Instruction3rc -> {
                                method.replaceInstruction(
                                    idx,
                                    BuilderInstruction3rc(
                                        Opcode.INVOKE_STATIC_RANGE,
                                        insn.startRegister,
                                        insn.registerCount,
                                        resolveFileLengthRef,
                                    ),
                                )
                                patchedFileLengths++
                            }
                        }
                    }
                }
            }

            // 6d. Mark single-item on-demand MediaStoreExtension scans
            if (hasRescanString) {
                val rescanMethod = currentClass.methods.firstOrNull { method ->
                    method.referencesString("Rescanning %s because of null fingerprint requested.")
                }
                val targetHelperRef = rescanMethod?.instructionsOrNull
                    ?.mapNotNull { insn ->
                        if (insn.opcode == Opcode.INVOKE_DIRECT || insn.opcode == Opcode.INVOKE_DIRECT_RANGE) {
                            (insn as? ReferenceInstruction)?.reference as? MethodReference
                        } else {
                            null
                        }
                    }
                    ?.firstOrNull { ref ->
                        ref.definingClass == currentClass.type &&
                            ref.parameterTypes.size == 4 &&
                            ref.parameterTypes[3] == "Ljava/util/Set;"
                    }
                val mutableHelper = targetHelperRef?.let { ref ->
                    mutableClass.methods.firstOrNull {
                        it.name == ref.name &&
                            it.returnType == ref.returnType &&
                            it.parameterTypes == ref.parameterTypes
                    }
                }
                if (mutableHelper != null) {
                    val exitIndices = mutableHelper.instructionsOrNull
                        ?.mapIndexedNotNull { idx, insn ->
                            if (insn.opcode == Opcode.RETURN_OBJECT ||
                                insn.opcode == Opcode.RETURN_VOID ||
                                insn.opcode == Opcode.THROW
                            ) {
                                idx
                            } else {
                                null
                            }
                        }
                        ?.asReversed()
                        .orEmpty()
                    for (exitIdx in exitIndices) {
                        mutableHelper.addInstruction(
                            exitIdx,
                            "invoke-static {}, $BRIDGE_CLASS->exitOnDemandFingerprint()V",
                        )
                    }
                    mutableHelper.addInstruction(
                        0,
                        "invoke-static {}, $BRIDGE_CLASS->enterOnDemandFingerprint()V",
                    )
                    patchedOnDemandScanners++
                }
            }

            // 7. Optional 200MB (209715200L) DEX constant bypass
            if (has200MbCandidate && currentClass.methods.any { find200MbWideLiteralIndices(it).isNotEmpty() }) {
                mutableClass.methods.forEach { method ->
                    val replaced = apply200MbBypassToMutableMethod(method)
                    if (replaced > 0) {
                        bypassedMethods++
                        bypassedInstructions += replaced
                    }
                }
            }
        }

        if (redirectedCallSites == 0) {
            throw PatchException("No ContentResolver media call sites were found to redirect")
        }
        PATCH_LOGGER.info("Redirected $redirectedCallSites ContentResolver media call sites to UsbMediaStoreBridge")
        PATCH_LOGGER.info("Patched $patchedDeviceFoldersSql Collections device-folders SQL return(s) with CROSS JOIN fix")
        PATCH_LOGGER.info("Patched $patchedFingerprintScanners FingerprintScanner method(s) for USB/SAF SHA-1 fingerprinting")
        PATCH_LOGGER.info("Patched $patchedFileLengths AllPhotosScan File.length() call(s) for immediate UIDT backup")
        PATCH_LOGGER.info("Patched $patchedOnDemandScanners on-demand MediaStoreExtension helper(s) for smart folder hashing")
        if (bypass200Mb) {
            PATCH_LOGGER.info("200MB DEX bypass: replaced $bypassedInstructions constant(s) across $bypassedMethods method(s)")
        }
    }
}

private fun MethodReference.isInterceptedContentResolverMethod(): Boolean {
    if (definingClass != CONTENT_RESOLVER_CLASS) return false
    val sig = "${name}(${parameterTypes.joinToString("")})${returnType}"
    return sig in INTERCEPTED_RESOLVER_SIGNATURES
}
