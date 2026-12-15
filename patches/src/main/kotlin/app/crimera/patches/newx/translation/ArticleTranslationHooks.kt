package app.crimera.patches.newx.translation

import app.crimera.bytecode.RegisterLimit
import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAllOrNull
import app.crimera.patches.newx.models.patchBridge
import app.crimera.patches.newx.models.requireBridge
import app.crimera.patches.newx.models.requirePublicFields
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.numberOfParameterRegisters
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.registersUsed
import app.morphe.util.cloneMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val ARTICLE_PACKAGE = "Lcom/x/article/content/"
private const val ARTICLE_TRANSLATOR_DESCRIPTOR =
    "Lapp/morphe/extension/newx/translation/ArticleTranslator;"
private const val ARTICLE_OBJECT_DESCRIPTOR = "Ljava/lang/Object;"
private const val ARTICLE_STRING_DESCRIPTOR = "Ljava/lang/String;"
private const val ARTICLE_LIST_DESCRIPTOR = "Ljava/util/List;"
private const val ARTICLE_ARRAY_LIST_DESCRIPTOR = "Ljava/util/ArrayList;"
private const val ARTICLE_MODIFIER_DESCRIPTOR = "Landroidx/compose/ui/Modifier;"
private const val ARTICLE_COMPOSER_DESCRIPTOR = "Landroidx/compose/runtime/Composer;"
private const val STRING_BUILDER_DESCRIPTOR = "Ljava/lang/StringBuilder;"

private val FIELD_WRITE_OPCODES =
    setOf(
        Opcode.IPUT,
        Opcode.IPUT_WIDE,
        Opcode.IPUT_OBJECT,
        Opcode.IPUT_BOOLEAN,
        Opcode.IPUT_BYTE,
        Opcode.IPUT_CHAR,
        Opcode.IPUT_SHORT,
    )

private val FIELD_READ_OPCODES =
    setOf(
        Opcode.IGET,
        Opcode.IGET_WIDE,
        Opcode.IGET_OBJECT,
        Opcode.IGET_BOOLEAN,
        Opcode.IGET_BYTE,
        Opcode.IGET_CHAR,
        Opcode.IGET_SHORT,
    )

private sealed interface ToStringToken {
    data class Literal(val value: String) : ToStringToken
    data class Field(val reference: FieldReference) : ToStringToken
    data object Other : ToStringToken
}

private fun Method.stringLiterals(): Set<String> =
    implementation?.instructions?.mapNotNull { ins ->
        ins.getReference<StringReference>()?.string
    }?.toSet().orEmpty()

private object ArticleContentFingerprint : Fingerprint(
    definingClass = ARTICLE_PACKAGE,
    name = "toString",
    returnType = ARTICLE_STRING_DESCRIPTOR,
    parameters = emptyList(),
    filters = listOf(string("ArticleContent(articleId=")),
    custom = { method, _ ->
        val literals = method.stringLiterals()
        ", title=" in literals && ", summary=" in literals && ", isDraft=" in literals && ", blocks=" in literals
    },
)

private object ArticleSummaryFingerprint : Fingerprint(
    definingClass = ARTICLE_PACKAGE,
    name = "toString",
    returnType = ARTICLE_STRING_DESCRIPTOR,
    parameters = emptyList(),
    filters = listOf(string("ArticleSummary(text=")),
    custom = { method, _ ->
        val literals = method.stringLiterals()
        ", isExpanded=" in literals && ", revealCount=" in literals
    },
)

private object ArticleTextBlockFingerprint : Fingerprint(
    definingClass = ARTICLE_PACKAGE,
    name = "toString",
    returnType = ARTICLE_STRING_DESCRIPTOR,
    parameters = emptyList(),
    filters = listOf(string("Text(kind=")),
    custom = { method, _ ->
        val literals = method.stringLiterals()
        ", text=" in literals && ", styles=" in literals && ", links=" in literals
    },
)

private object ArticleMarkdownBlockFingerprint : Fingerprint(
    definingClass = ARTICLE_PACKAGE,
    name = "toString",
    returnType = ARTICLE_STRING_DESCRIPTOR,
    parameters = emptyList(),
    filters = listOf(string("Markdown(markdown=")),
)

private object ArticleMediaBlockFingerprint : Fingerprint(
    definingClass = ARTICLE_PACKAGE,
    name = "toString",
    returnType = ARTICLE_STRING_DESCRIPTOR,
    parameters = emptyList(),
    filters = listOf(string("Media(items=")),
    custom = { method, _ ->
        ", caption=" in method.stringLiterals()
    },
)

internal fun patchArticleAutoTranslation() {
    val contentMatch = ArticleContentFingerprint.scopedMatchAllOrNull().orEmpty().let { matches ->
        requireExactlyOne("NewX article content model", matches)
    }
    val summaryMatch = ArticleSummaryFingerprint.scopedMatchAllOrNull().orEmpty().let { matches ->
        requireExactlyOne("NewX article summary model", matches)
    }
    val textBlockMatch = ArticleTextBlockFingerprint.scopedMatchAllOrNull().orEmpty().let { matches ->
        requireExactlyOne("NewX article text block model", matches)
    }
    val markdownBlockMatch = ArticleMarkdownBlockFingerprint.scopedMatchAllOrNull().orEmpty().let { matches ->
        requireExactlyOne("NewX article markdown block model", matches)
    }
    val mediaBlockMatch = ArticleMediaBlockFingerprint.scopedMatchAllOrNull().orEmpty().let { matches ->
        requireExactlyOne("NewX article media block model", matches)
    }

    val contentClass = mutableClassDefBy(contentMatch.originalClassDef.type)
    val summaryClass = mutableClassDefBy(summaryMatch.originalClassDef.type)
    val textBlockClass = mutableClassDefBy(textBlockMatch.originalClassDef.type)
    val markdownBlockClass = mutableClassDefBy(markdownBlockMatch.originalClassDef.type)
    val mediaBlockClass = mutableClassDefBy(mediaBlockMatch.originalClassDef.type)
    listOf(contentClass, summaryClass, textBlockClass, markdownBlockClass, mediaBlockClass).forEach { klass ->
        if (!AccessFlags.PUBLIC.isSet(klass.accessFlags)) {
            throw PatchException("NewX article model type is not public: ${klass.type}")
        }
    }

    val contentInstanceFields = contentClass.fields.filter { !AccessFlags.STATIC.isSet(it.accessFlags) }
    val contentToStringTokens = contentMatch.originalMethod.flattenToStringTokens()
    val articleIdField = contentToStringTokens.requireFieldAfterLabel(
        "ArticleContent(articleId=",
        ARTICLE_STRING_DESCRIPTOR,
        "NewX ArticleContent articleId field",
    )
    val titleField = contentToStringTokens.requireFieldAfterLabel(
        ", title=",
        ARTICLE_STRING_DESCRIPTOR,
        "NewX ArticleContent title field",
    )
    val summaryField = contentToStringTokens.requireFieldAfterLabel(
        ", summary=",
        ARTICLE_STRING_DESCRIPTOR,
        "NewX ArticleContent summary field",
    )
    val isDraftField = contentToStringTokens.requireFieldAfterLabel(
        ", isDraft=",
        "Z",
        "NewX ArticleContent isDraft field",
    )
    val postTextField = requireExactlyOne(
        "NewX article content postText field",
        contentInstanceFields.filter { it.type == textBlockClass.type },
    )
    val blocksField = requireExactlyOne(
        "NewX article content blocks field",
        contentInstanceFields.filter { it.type == ARTICLE_ARRAY_LIST_DESCRIPTOR },
    )

    val contentCtor = requireExactlyOne(
        "NewX article content primary constructor",
        contentClass.methods.filter { method ->
            method.name == "<init>" && method.parameterTypes.size == contentInstanceFields.size
        },
    )
    val contentCtorFields = resolveConstructorParameterFields(contentCtor, contentClass.type)
    contentClass.requirePublicFields(
        (contentCtorFields + listOf(articleIdField, titleField, summaryField, isDraftField))
            .distinctBy { it.toString() },
    )

    val summaryInstanceFields = summaryClass.fields.filter { !AccessFlags.STATIC.isSet(it.accessFlags) }
    val summaryTextField = requireExactlyOne(
        "NewX article summary text field",
        summaryInstanceFields.filter { it.type == ARTICLE_STRING_DESCRIPTOR },
    )
    val summaryExpandedField = requireExactlyOne(
        "NewX article summary isExpanded field",
        summaryInstanceFields.filter { it.type == "Z" },
    )
    val summaryRevealField = requireExactlyOne(
        "NewX article summary revealCount field",
        summaryInstanceFields.filter { it.type == "I" },
    )
    val summaryCtor = requireExactlyOne(
        "NewX article summary constructor",
        summaryClass.methods.filter { method ->
            method.name == "<init>" &&
                method.parameterTypes.map(CharSequence::toString) == listOf(ARTICLE_STRING_DESCRIPTOR, "Z", "I")
        },
    )
    summaryClass.requirePublicFields(listOf(summaryTextField, summaryExpandedField, summaryRevealField))

    val textBlockInstanceFields = textBlockClass.fields.filter { !AccessFlags.STATIC.isSet(it.accessFlags) }
    val textKindField = requireExactlyOne(
        "NewX article text block kind field",
        textBlockInstanceFields.filter {
            it.type != ARTICLE_STRING_DESCRIPTOR && it.type != ARTICLE_LIST_DESCRIPTOR
        },
    )
    val textValueField = requireExactlyOne(
        "NewX article text block text field",
        textBlockInstanceFields.filter { it.type == ARTICLE_STRING_DESCRIPTOR },
    )
    val textBlockCtor = requireExactlyOne(
        "NewX article text block constructor",
        textBlockClass.methods.filter { method ->
            method.name == "<init>" &&
                method.parameterTypes.map(CharSequence::toString) ==
                listOf(textKindField.type, ARTICLE_STRING_DESCRIPTOR, ARTICLE_LIST_DESCRIPTOR, ARTICLE_LIST_DESCRIPTOR)
        },
    )
    textBlockClass.requirePublicFields(listOf(textKindField, textValueField))

    val markdownTextField = requireExactlyOne(
        "NewX article markdown block text field",
        markdownBlockClass.fields.filter {
            !AccessFlags.STATIC.isSet(it.accessFlags) && it.type == ARTICLE_STRING_DESCRIPTOR
        },
    )
    val markdownCtor = requireExactlyOne(
        "NewX article markdown block constructor",
        markdownBlockClass.methods.filter { method ->
            method.name == "<init>" &&
                method.parameterTypes.map(CharSequence::toString) == listOf(ARTICLE_STRING_DESCRIPTOR)
        },
    )
    markdownBlockClass.requirePublicFields(listOf(markdownTextField))

    val mediaInstanceFields = mediaBlockClass.fields.filter { !AccessFlags.STATIC.isSet(it.accessFlags) }
    val mediaItemsField = requireExactlyOne(
        "NewX article media block items field",
        mediaInstanceFields.filter { it.type == ARTICLE_ARRAY_LIST_DESCRIPTOR },
    )
    val mediaCaptionField = requireExactlyOne(
        "NewX article media block caption field",
        mediaInstanceFields.filter { it.type == ARTICLE_STRING_DESCRIPTOR },
    )
    val mediaCtor = requireExactlyOne(
        "NewX article media block constructor",
        mediaBlockClass.methods.filter { method ->
            method.name == "<init>" && method.parameterTypes.size == 2 &&
                method.parameterTypes.map(CharSequence::toString).toSet() ==
                setOf(ARTICLE_STRING_DESCRIPTOR, mediaItemsField.type)
        },
    )
    mediaBlockClass.requirePublicFields(listOf(mediaItemsField, mediaCaptionField))

    val extensionClass = mutableClassDefBy(ARTICLE_TRANSLATOR_DESCRIPTOR)

    fun readFieldBridge(name: String, owner: String, field: FieldReference, returnType: String) {
        val bridge = extensionClass.requireBridge(name, ARTICLE_OBJECT_DESCRIPTOR, returnType)
        bridge.patchBridge {
            val reg = bridge.p0Register
            checkCast(reg, owner)
            iget(reg, reg, field)
            if (returnType == "Z") returnValue(reg) else returnObject(reg)
        }
    }

    readFieldBridge("readArticleId", contentClass.type, articleIdField, ARTICLE_STRING_DESCRIPTOR)
    readFieldBridge("readArticleTitle", contentClass.type, titleField, ARTICLE_STRING_DESCRIPTOR)
    readFieldBridge("readArticleSummary", contentClass.type, summaryField, ARTICLE_STRING_DESCRIPTOR)
    readFieldBridge("isArticleDraft", contentClass.type, isDraftField, "Z")
    readFieldBridge("readArticlePostText", contentClass.type, postTextField, ARTICLE_OBJECT_DESCRIPTOR)
    readFieldBridge("readArticleBlocks", contentClass.type, blocksField, ARTICLE_ARRAY_LIST_DESCRIPTOR)
    readFieldBridge("readSummaryText", summaryClass.type, summaryTextField, ARTICLE_STRING_DESCRIPTOR)
    readFieldBridge("readTextBlockString", textBlockClass.type, textValueField, ARTICLE_STRING_DESCRIPTOR)
    readFieldBridge("readMarkdownText", markdownBlockClass.type, markdownTextField, ARTICLE_STRING_DESCRIPTOR)
    readFieldBridge("readMediaCaption", mediaBlockClass.type, mediaCaptionField, ARTICLE_STRING_DESCRIPTOR)

    fun instanceOfBridge(name: String, targetType: String) {
        val bridge = extensionClass.requireBridge(name, ARTICLE_OBJECT_DESCRIPTOR, "Z")
        bridge.patchBridge {
            val reg = bridge.p0Register
            instanceOf(reg, reg, targetType)
            returnValue(reg)
        }
    }

    instanceOfBridge("isTextBlock", textBlockClass.type)
    instanceOfBridge("isMarkdownBlock", markdownBlockClass.type)
    instanceOfBridge("isMediaBlock", mediaBlockClass.type)

    // copyArticleContent(original, title, summary, postText, blocks) -> Object
    patchCopyArticleContentBridge(
        extensionClass = extensionClass,
        contentClass = contentClass,
        contentCtor = contentCtor,
        contentCtorFields = contentCtorFields,
        titleField = titleField,
        summaryField = summaryField,
        postTextField = postTextField,
        blocksField = blocksField,
    )

    // copyArticleSummary(original, text) -> Object
    val copySummary = extensionClass.requireBridge(
        "copyArticleSummary",
        "$ARTICLE_OBJECT_DESCRIPTOR$ARTICLE_STRING_DESCRIPTOR",
        ARTICLE_OBJECT_DESCRIPTOR,
    ).withWideLocals(extensionClass, 5)
    copySummary.patchBridge {
        val orig = copySummary.p0Register
        val newText = orig + 1
        move(0, orig, ARTICLE_OBJECT_DESCRIPTOR)
        checkCast(0, summaryClass.type)
        newInstance(1, summaryClass.type)
        move(2, newText, ARTICLE_STRING_DESCRIPTOR)
        iget(3, 0, summaryExpandedField)
        iget(4, 0, summaryRevealField)
        invokeDirect(summaryCtor, 1, 2, 3, 4)
        returnObject(1)
    }

    // copyTextBlock(original, text) -> Object
    val copyText = extensionClass.requireBridge(
        "copyTextBlock",
        "$ARTICLE_OBJECT_DESCRIPTOR$ARTICLE_STRING_DESCRIPTOR",
        ARTICLE_OBJECT_DESCRIPTOR,
    ).withWideLocals(extensionClass, 6)
    copyText.patchBridge {
        val orig = copyText.p0Register
        val newText = orig + 1
        move(0, orig, ARTICLE_OBJECT_DESCRIPTOR)
        checkCast(0, textBlockClass.type)
        newInstance(1, textBlockClass.type)
        iget(2, 0, textKindField)
        move(3, newText, ARTICLE_STRING_DESCRIPTOR)
        invokeStatic(methodReference("Ljava/util/Collections;->emptyList()Ljava/util/List;"))
        moveResult(4, ARTICLE_LIST_DESCRIPTOR)
        move(5, 4, ARTICLE_LIST_DESCRIPTOR)
        invokeDirect(textBlockCtor, 1, 2, 3, 4, 5)
        returnObject(1)
    }

    // createMarkdownBlock(text) -> Object
    val createMarkdown = extensionClass.requireBridge(
        "createMarkdownBlock",
        ARTICLE_STRING_DESCRIPTOR,
        ARTICLE_OBJECT_DESCRIPTOR,
    ).withWideLocals(extensionClass, 2)
    createMarkdown.patchBridge {
        val text = createMarkdown.p0Register
        newInstance(0, markdownBlockClass.type)
        move(1, text, ARTICLE_STRING_DESCRIPTOR)
        invokeDirect(markdownCtor, 0, 1)
        returnObject(0)
    }

    // copyMediaBlock(original, caption) -> Object
    val copyMedia = extensionClass.requireBridge(
        "copyMediaBlock",
        "$ARTICLE_OBJECT_DESCRIPTOR$ARTICLE_STRING_DESCRIPTOR",
        ARTICLE_OBJECT_DESCRIPTOR,
    ).withWideLocals(extensionClass, 4)
    val mediaCaptionFirst = mediaCtor.parameterTypes.firstOrNull()?.toString() == ARTICLE_STRING_DESCRIPTOR
    copyMedia.patchBridge {
        val orig = copyMedia.p0Register
        val newCaption = orig + 1
        move(0, orig, ARTICLE_OBJECT_DESCRIPTOR)
        checkCast(0, mediaBlockClass.type)
        newInstance(1, mediaBlockClass.type)
        if (mediaCaptionFirst) {
            move(2, newCaption, ARTICLE_STRING_DESCRIPTOR)
            iget(3, 0, mediaItemsField)
        } else {
            iget(2, 0, mediaItemsField)
            move(3, newCaption, ARTICLE_STRING_DESCRIPTOR)
        }
        invokeDirect(mediaCtor, 1, 2, 3)
        returnObject(1)
    }

    // Hook the native article content composable right after startRestartGroup (and its optional
    // move-result-object) so Compose tracks MutableState reads in this scope and recomposes.
    val articleReaderMethod = resolveArticleReaderComposable(contentClass.type, summaryClass.type)
    hookArticleReaderComposable(articleReaderMethod, contentClass.type, summaryClass.type)
}

/**
 * Flattens both direct `StringBuilder` writes and chained R8-outlined static `StringBuilder`
 * formatter helpers into the exact emission order of literals and instance fields in `toString()`.
 */
private fun Method.flattenToStringTokens(): List<ToStringToken> {
    val insns = implementation?.instructions?.toList()
        ?: throw PatchException("toString method has no implementation: $this")

    fun tokenForRegister(callIndex: Int, register: Int): ToStringToken {
        var currentRegister = register
        for (index in callIndex - 1 downTo 0) {
            val ins = insns[index]
            if (ins.opcode in MOVE_OPCODES && ins is TwoRegisterInstruction && ins.registerA == currentRegister) {
                currentRegister = ins.registerB
                continue
            }
            if (ins is OneRegisterInstruction && ins.opcode.setsWideRegister() && ins.registerA + 1 == currentRegister) {
                return ToStringToken.Other
            }
            if (ins is OneRegisterInstruction && ins.opcode.setsRegister() && ins.registerA == currentRegister) {
                return when (ins.opcode) {
                    Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO ->
                        ins.getReference<StringReference>()?.string?.let(ToStringToken::Literal)
                            ?: ToStringToken.Other
                    in FIELD_READ_OPCODES ->
                        ins.getReference<FieldReference>()
                            ?.takeIf { it.definingClass == definingClass }
                            ?.let(ToStringToken::Field)
                            ?: ToStringToken.Other
                    else -> ToStringToken.Other
                }
            }
        }
        return ToStringToken.Other
    }

    val tokens = mutableListOf<ToStringToken>()
    for ((callIndex, ins) in insns.withIndex()) {
        val ref = ins.getReference<MethodReference>() ?: continue
        when {
            ref.definingClass == STRING_BUILDER_DESCRIPTOR &&
                ((ref.name == "<init>" && ref.parameterTypes.size == 1) || ref.name == "append") -> {
                val argReg = ins.registersUsed.getOrNull(1) ?: continue
                tokens += tokenForRegister(callIndex, argReg)
            }
            ins.opcode in setOf(Opcode.INVOKE_STATIC, Opcode.INVOKE_STATIC_RANGE) -> {
                val helperOrder = classDefByOrNull(ref.definingClass)?.methods
                    ?.singleOrNull { it.toMethodReference().toString() == ref.toString() }
                    ?.stringBuilderParameterOrder() ?: continue
                val args = ins.registersUsed
                for (slot in helperOrder) {
                    val argReg = args.getOrNull(slot) ?: continue
                    tokens += tokenForRegister(callIndex, argReg)
                }
            }
        }
    }
    return tokens
}

private fun List<ToStringToken>.requireFieldAfterLabel(
    label: String,
    expectedType: String,
    diagnosticName: String,
): FieldReference {
    val candidates = zipWithNext().mapNotNull { (prev, next) ->
        if (prev is ToStringToken.Literal && prev.value == label && next is ToStringToken.Field) {
            next.reference
        } else {
            null
        }
    }.distinctBy { it.toString() }
    val field = requireExactlyOne(diagnosticName, candidates)
    if (field.type != expectedType) {
        throw PatchException("Unexpected $diagnosticName type: expected $expectedType, found $field")
    }
    return field
}

private fun patchCopyArticleContentBridge(
    extensionClass: MutableClass,
    contentClass: MutableClass,
    contentCtor: Method,
    contentCtorFields: List<FieldReference>,
    titleField: FieldReference,
    summaryField: FieldReference,
    postTextField: FieldReference,
    blocksField: FieldReference,
) {
    val ctorWordCount = contentCtor.parameterTypes.sumOf { type ->
        if (type.toString() == "J" || type.toString() == "D") 2 else 1
    }
    // v0 = original (4-bit), v1..v2 = 4-bit scratch (2 slots for wide iget),
    // v3 = newInstance, v4..(3 + ctorWordCount) = constructor arguments.
    val rangeStart = 3
    val neededLocals = rangeStart + 1 + ctorWordCount
    val bridge = extensionClass.requireBridge(
        "copyArticleContent",
        "$ARTICLE_OBJECT_DESCRIPTOR$ARTICLE_STRING_DESCRIPTOR$ARTICLE_STRING_DESCRIPTOR$ARTICLE_OBJECT_DESCRIPTOR$ARTICLE_ARRAY_LIST_DESCRIPTOR",
        ARTICLE_OBJECT_DESCRIPTOR,
    ).withWideLocals(extensionClass, neededLocals)

    bridge.patchBridge {
        val origParam = bridge.p0Register
        val titleParam = origParam + 1
        val summaryParam = origParam + 2
        val postTextParam = origParam + 3
        val blocksParam = origParam + 4

        move(0, origParam, ARTICLE_OBJECT_DESCRIPTOR)
        checkCast(0, contentClass.type)

        var slot = rangeStart + 1
        contentCtorFields.forEach { field ->
            val descriptor = field.type
            val isWide = descriptor == "J" || descriptor == "D"
            when (field.toString()) {
                titleField.toString() -> move(slot, titleParam, ARTICLE_STRING_DESCRIPTOR)
                summaryField.toString() -> move(slot, summaryParam, ARTICLE_STRING_DESCRIPTOR)
                postTextField.toString() -> {
                    move(1, postTextParam, ARTICLE_OBJECT_DESCRIPTOR)
                    checkCast(1, descriptor)
                    move(slot, 1, descriptor)
                }
                blocksField.toString() -> {
                    move(1, blocksParam, ARTICLE_OBJECT_DESCRIPTOR)
                    checkCast(1, descriptor)
                    move(slot, 1, descriptor)
                }
                else -> {
                    iget(1, 0, field)
                    move(slot, 1, descriptor)
                }
            }
            slot += if (isWide) 2 else 1
        }

        newInstance(rangeStart, contentClass.type)
        val invokeRegs = (rangeStart until slot).toList().toIntArray()
        invokeDirect(contentCtor, *invokeRegs)
        returnObject(rangeStart)
    }
}

private fun resolveArticleReaderComposable(
    contentDescriptor: String,
    summaryDescriptor: String,
): MutableMethod {
    val matches =
        Fingerprint(
            definingClass = ARTICLE_PACKAGE,
            returnType = "V",
            custom = { method, _ ->
                if (!AccessFlags.STATIC.isSet(method.accessFlags)) return@Fingerprint false
                val params = method.parameterTypes.map(CharSequence::toString)
                params.contains(contentDescriptor) &&
                    params.contains(summaryDescriptor) &&
                    params.contains(ARTICLE_MODIFIER_DESCRIPTOR) &&
                    params.contains(ARTICLE_COMPOSER_DESCRIPTOR)
            },
        ).scopedMatchAllOrNull().orEmpty()
    return requireExactlyOne("NewX article reader composable", matches).method
}

private fun hookArticleReaderComposable(
    method: MutableMethod,
    contentDescriptor: String,
    summaryDescriptor: String,
) {
    val params = method.parameterTypes.map(CharSequence::toString)
    val contentParamIndex = requireExactlyOne(
        "NewX article reader ArticleContent parameter",
        params.withIndex().filter { it.value == contentDescriptor },
    ).index
    val summaryParamIndex = requireExactlyOne(
        "NewX article reader ArticleSummary parameter",
        params.withIndex().filter { it.value == summaryDescriptor },
    ).index

    val instructions = method.instructions.toList()
    val startRestartIndex = requireExactlyOne(
        "NewX article reader startRestartGroup call",
        instructions.withIndex().filter { (index, instruction) ->
            if (index > 40) return@filter false
            if (instruction.opcode !in setOf(Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_VIRTUAL_RANGE)) return@filter false
            val ref = instruction.getReference<MethodReference>() ?: return@filter false
            ref.definingClass.startsWith("Landroidx/compose/runtime/") &&
                ref.parameterTypes.map(CharSequence::toString) == listOf("I") &&
                ref.returnType == ref.definingClass
        },
    ).index

    val hookIndex =
        if (instructions.getOrNull(startRestartIndex + 1)?.opcode == Opcode.MOVE_RESULT_OBJECT) {
            startRestartIndex + 2
        } else {
            startRestartIndex + 1
        }

    val contentReg = method.articleParameterRegister(contentParamIndex)
    val summaryReg = method.articleParameterRegister(summaryParamIndex)

    method.insertHook(index = hookIndex, relocateBranchTargets = true) {
        val contentScratch = scratchRegister(RegisterLimit.FOUR_BIT)
        val summaryScratch = scratchRegister(RegisterLimit.FOUR_BIT)

        move(contentScratch, contentReg, ARTICLE_OBJECT_DESCRIPTOR)
        move(summaryScratch, summaryReg, ARTICLE_OBJECT_DESCRIPTOR)
        invokeStatic(
            methodReference(
                "$ARTICLE_TRANSLATOR_DESCRIPTOR->translateArticleSummary(" +
                    "$ARTICLE_OBJECT_DESCRIPTOR$ARTICLE_OBJECT_DESCRIPTOR)$ARTICLE_OBJECT_DESCRIPTOR",
            ),
            contentScratch,
            summaryScratch,
        )
        moveResult(summaryScratch, ARTICLE_OBJECT_DESCRIPTOR)
        checkCast(summaryScratch, summaryDescriptor)
        move(summaryReg, summaryScratch, summaryDescriptor)

        move(contentScratch, contentReg, ARTICLE_OBJECT_DESCRIPTOR)
        invokeStatic(
            methodReference(
                "$ARTICLE_TRANSLATOR_DESCRIPTOR->translateArticleContent(" +
                    "$ARTICLE_OBJECT_DESCRIPTOR)$ARTICLE_OBJECT_DESCRIPTOR",
            ),
            contentScratch,
        )
        moveResult(contentScratch, ARTICLE_OBJECT_DESCRIPTOR)
        checkCast(contentScratch, contentDescriptor)
        move(contentReg, contentScratch, contentDescriptor)
    }
}

private val MOVE_OPCODES =
    setOf(
        Opcode.MOVE,
        Opcode.MOVE_FROM16,
        Opcode.MOVE_16,
        Opcode.MOVE_WIDE,
        Opcode.MOVE_WIDE_FROM16,
        Opcode.MOVE_WIDE_16,
        Opcode.MOVE_OBJECT,
        Opcode.MOVE_OBJECT_FROM16,
        Opcode.MOVE_OBJECT_16,
    )

internal fun resolveConstructorParameterFields(
    constructor: Method,
    ownerDescriptor: String,
): List<FieldReference> {
    val impl = constructor.implementation
        ?: throw PatchException("Constructor has no implementation: $constructor")
    val instructions = impl.instructions.toList()
    val p0 = impl.registerCount - (1 + constructor.parameterTypes.sumOf { type ->
        if (type.toString() == "J" || type.toString() == "D") 2 else 1
    })
    val regOwner = mutableMapOf<Int, Int>()
    var reg = p0 + 1
    constructor.parameterTypes.forEachIndexed { paramIndex, type ->
        regOwner[reg] = paramIndex
        reg += if (type.toString() == "J" || type.toString() == "D") 2 else 1
    }

    val fieldsByParam = Array(constructor.parameterTypes.size) { mutableListOf<FieldReference>() }
    for (instruction in instructions) {
        when {
            instruction.opcode in MOVE_OPCODES -> {
                val two = instruction as TwoRegisterInstruction
                val owner = regOwner[two.registerB]
                if (owner != null) {
                    regOwner[two.registerA] = owner
                } else {
                    regOwner.remove(two.registerA)
                }
            }
            instruction.opcode in FIELD_WRITE_OPCODES -> {
                val field = instruction.getReference<FieldReference>()
                val two = instruction as? TwoRegisterInstruction
                if (field != null && two != null && field.definingClass == ownerDescriptor) {
                    val owner = regOwner[two.registerA]
                    if (owner != null) {
                        fieldsByParam[owner] += field
                    }
                }
            }
            instruction is OneRegisterInstruction && instruction.opcode.setsRegister() -> {
                regOwner.remove(instruction.registerA)
            }
        }
    }

    return fieldsByParam.mapIndexed { paramIndex, candidates ->
        requireExactlyOne(
            "Constructor parameter #$paramIndex field in $constructor",
            candidates.distinctBy { it.toString() },
        )
    }
}

private fun MutableMethod.withWideLocals(owner: MutableClass, locals: Int): MutableMethod {
    val impl = implementation
        ?: throw PatchException("NewX article bridge has no implementation: $this")
    val currentLocals = impl.registerCount - numberOfParameterRegisters
    if (currentLocals >= locals) return this
    return cloneMutable(additionalRegisters = locals - currentLocals).also { clone ->
        owner.methods.remove(this)
        owner.methods.add(clone)
    }
}

private fun MutableMethod.articleParameterRegister(parameterIndex: Int): Int {
    val parameterStart = p0Register + if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1
    return parameterStart + parameterTypes.take(parameterIndex).sumOf { type ->
        if (type.toString() == "J" || type.toString() == "D") 2 else 1
    }
}
