package app.crimera.patches.newx.misc.postoptions

import app.crimera.patches.common.ApkScoped
import app.crimera.patches.common.OBJECT_MOVE_OPCODES
import app.crimera.patches.newx.misc.extension.newXInitHook
import app.crimera.patches.newx.misc.inlineactions.argumentRegister
import app.crimera.patches.newx.misc.inlineactions.destinationRegisterOrNull
import app.crimera.patches.newx.misc.inlineactions.provesParameterValue
import app.crimera.patches.newx.misc.inlineactions.provesValueFromInstructionOnSourcePaths
import app.crimera.patches.newx.misc.inlineactions.valueReachesOnSomePath
import app.crimera.patches.newx.models.resolvedNewXInlineActionModels
import app.crimera.patches.newx.models.newXInlineActionModelResolutionPatch
import app.crimera.patches.newx.models.fieldForToStringLabel
import app.crimera.patches.newx.settings.newXSettingsPatch
import app.crimera.patches.newx.utils.Constants.POST_OPTIONS_FILTER_DESCRIPTOR
import app.crimera.bytecode.Target
import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.isObjectDescriptor
import app.crimera.patches.common.isAssignableTo
import app.crimera.patches.common.parameterDescriptors
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.requireAtMostOne
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchDefinition
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.cloneParameters
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.Match
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.numberOfParameterRegisters
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.util.LinkedHashMap

private const val POST_OPTIONS_STATE_PREFIX = "PostOptionsState(showOptionsDialog="
private const val POST_OPTIONS_LIST_PREFIX = ", options="
private const val CONTEXT = "Landroid/content/Context;"
private const val NEWX_UTILS = "Lapp/morphe/extension/newx/utils/NewXUtils;"
private const val OBJECT_DESCRIPTOR = "Ljava/lang/Object;"
private const val LIST_DESCRIPTOR = "Ljava/util/List;"
private const val STRING_DESCRIPTOR = "Ljava/lang/String;"
private const val ADD_OPTION_SIGNATURE = "addOption($LIST_DESCRIPTOR)$LIST_DESCRIPTOR"
private const val LABEL_FOR_SIGNATURE = "labelFor($OBJECT_DESCRIPTOR$OBJECT_DESCRIPTOR)$STRING_DESCRIPTOR"
private const val USES_ICON_SIGNATURE = "usesIcon($OBJECT_DESCRIPTOR)Z"
private const val HANDLE_OPTION_ACTION_SIGNATURE = "handleOptionAction($OBJECT_DESCRIPTOR$OBJECT_DESCRIPTOR)Z"

internal const val BROWSE_OBJECT_ACTION = "None"
internal const val FILTERED_REPLIES_ACTION = "ServerFeedbackAction"
internal const val TRANSLATE_ACTION = "ProtectedRetweetEdu"

/** NewX icon resource initialization emits the field assignment within this small block. */
private const val ICON_FIELD_INITIALIZATION_WINDOW = 4

private data class PostOptionContribution(
    val handlerDescriptor: String,
    val actionName: String,
    val iconResourceName: String,
    val order: Int,
)

private object PostOptionContributionIndex {
    private val contributions = ApkScoped { LinkedHashMap<String, PostOptionContribution>() }

    @Synchronized
    fun register(contribution: PostOptionContribution) {
        val apkContributions = contributions.get()
        val existing = apkContributions[contribution.handlerDescriptor]
        check(existing == null || existing == contribution) {
            "Conflicting NewX post-option contribution: ${contribution.handlerDescriptor}"
        }
        apkContributions[contribution.handlerDescriptor] = contribution
    }

    @Synchronized
    fun takeSnapshot(): List<PostOptionContribution> {
        val apkContributions = contributions.get()
        val snapshot = apkContributions.values.sortedBy(PostOptionContribution::order)
        apkContributions.clear()
        return snapshot
    }

    @Synchronized
    fun clear() {
        contributions.get().clear()
    }
}

private object PostOptionsStateFingerprint : Fingerprint(
    returnType = "Ljava/lang/String;",
    filters =
        listOf(
            app.morphe.patcher.string(POST_OPTIONS_STATE_PREFIX),
            app.morphe.patcher.string(POST_OPTIONS_LIST_PREFIX),
        ),
)

private object PostOptionsPresenterFingerprint : Fingerprint(
    name = "<init>",
    returnType = "V",
    filters =
        listOf(
            fieldAccess(
                opcode = Opcode.IPUT_OBJECT,
                definingClass = "this",
                type = "Lcom/x/models/timelines/items/",
            ),
            fieldAccess(
                opcode = Opcode.IPUT_OBJECT,
                definingClass = "this",
                type = CONTEXT,
            ),
            fieldAccess(
                opcode = Opcode.IPUT_OBJECT,
                definingClass = "this",
                type = "Lkotlinx/coroutines/channels/",
            ),
        ),
)

internal fun PatchDefinition.newXPostOption(
    handlerDescriptor: String,
    actionName: String,
    iconResourceName: String,
    order: Int,
) {
    dependsOn(
        newXPostOptionContributionPatch(
            PostOptionContribution(
                handlerDescriptor = handlerDescriptor,
                actionName = actionName,
                iconResourceName = iconResourceName,
                order = order,
            ),
        ),
    )
}

private fun newXPostOptionContributionPatch(contribution: PostOptionContribution) =
    patch(default = false) {
        dependsOn(newXPostOptionsPatch)

        execute {
            PostOptionContributionIndex.register(contribution)
        }
    }

private val newXPostOptionsPatch =
    patch(default = false) {
        dependsOn(newXSettingsPatch, newXInlineActionModelResolutionPatch)

        execute {
            PostOptionContributionIndex.clear()
            val applicationOnCreate = newXInitHook.fingerprint.method
            // The Application is a Context, so its receiver is the only argument.
            applicationOnCreate.insertHook(0, relocateBranchTargets = false) {
                invokeStatic(
                    methodReference("$NEWX_UTILS->initialize($CONTEXT)V"),
                    applicationOnCreate.p0Register,
                )
            }
        }

        finalize {
            val contributions = PostOptionContributionIndex.takeSnapshot()
            if (contributions.isEmpty()) throw PatchException("No NewX post-menu options were registered")

            validateActionCarriers(contributions)
            injectOptionList(contributions)
            injectLabelsAndIcons(contributions)
            injectActionHandlers(contributions)
        }
    }

private fun validateActionCarriers(contributions: List<PostOptionContribution>) {
    val postActionType = resolvedNewXInlineActionModels().postActionTypeDescriptor
    val actionType = mutableClassDefBy(postActionType)
    val missing =
        contributions
            .map(PostOptionContribution::actionName)
            .distinct()
            .filter { actionName ->
                actionType.fields.none { field -> field.name == actionName && field.type == postActionType }
            }
    if (missing.isNotEmpty()) {
        throw PatchException("Missing NewX post-menu action carriers: ${missing.joinToString()}")
    }

    val duplicates =
        contributions
            .groupingBy(PostOptionContribution::actionName)
            .eachCount()
            .filterValues { count -> count > 1 }
            .keys
    if (duplicates.isNotEmpty()) {
        throw PatchException("Duplicate NewX post-menu action carriers: ${duplicates.joinToString()}")
    }
}

private fun injectOptionList(contributions: List<PostOptionContribution>) {
    val state = resolvePostOptionsStateConstructor()
    val stateConstructor = state.match.method
    // Handler calls are chained on the options-list parameter, in registration order.
    val listRegister = stateConstructor.p0Register + state.optionsParameterOffset
    stateConstructor.insertHook(0, relocateBranchTargets = false) {
        contributions.forEach { contribution ->
            invokeStatic(
                methodReference("${contribution.handlerDescriptor}->$ADD_OPTION_SIGNATURE"),
                listRegister,
            )
            moveResult(listRegister, LIST_DESCRIPTOR)
        }
    }
}

internal data class PostOptionsStateConstructor(
    val match: Match,
    val optionsField: FieldReference,
    val optionsParameterOffset: Int,
)

internal fun resolvePostOptionsStateConstructor(): PostOptionsStateConstructor {
    val stateMatch = requireExactlyOne("NewX post-options state", PostOptionsStateFingerprint.matchAll())
    // 12.57 的 toString 把 options／feedbackPrompts／showSendMoney 一起交給共用 helper 輸出，
    // 字串標籤不再緊鄰欄位存取，會對到後面的 showSendMoney（Z）。此時退回狀態類別內唯一的 List 欄位。
    val labelled = runCatching { stateMatch.fieldForToStringLabel(POST_OPTIONS_LIST_PREFIX) }.getOrNull()
    val optionsField = labelled?.takeIf { it.type == LIST_DESCRIPTOR } ?: run {
        val stateClass = classDefByOrNull(stateMatch.method.definingClass)
            ?: throw PatchException("NewX post-options state class not found: ${stateMatch.method.definingClass}")
        val field = requireExactlyOne(
            "NewX post-options list field",
            stateClass.fields.filter { !AccessFlags.STATIC.isSet(it.accessFlags) && it.type == LIST_DESCRIPTOR },
        )
        ImmutableFieldReference(stateClass.type, field.name, field.type) as FieldReference
    }
    // The hooks replace this field's value with a List, not an arbitrary concrete collection.
    if (optionsField.type != LIST_DESCRIPTOR) {
        throw PatchException("NewX post-options field no longer accepts List: $optionsField")
    }
    val constructor = requireExactlyOne(
        "NewX post-options state constructor",
        Fingerprint(
            classFingerprint = PostOptionsStateFingerprint,
            name = "<init>",
            returnType = "V",
            filters = listOf(fieldAccess(opcode = Opcode.IPUT_OBJECT, reference = optionsField)),
        ).matchAll(),
    )
    return PostOptionsStateConstructor(
        constructor,
        optionsField,
        postOptionsParameterOffset(constructor.originalMethod, optionsField),
    )
}

/** Trace the actual options-field input; unrelated constructor parameters are not the hook ABI. */
private fun postOptionsParameterOffset(method: Method, optionsField: FieldReference): Int {
    val code = method.instructions.toList()
    val storeIndex = postOptionsListStoreIndex(method, optionsField)
    if (method.implementation!!.tryBlocks.isNotEmpty() || code.take(storeIndex).any { it is OffsetInstruction }) {
        throw PatchException("NewX post-options constructor has non-linear options initialization: $method")
    }
    val receiver = method.implementation!!.registerCount - method.numberOfParameterRegisters
    val origins = mutableMapOf(receiver to 0)
    var offset = 1
    method.parameterTypes.forEach { type ->
        if (type.toString() == LIST_DESCRIPTOR) origins[receiver + offset] = offset
        offset += if (type.toString() in setOf("J", "D")) 2 else 1
    }
    var filteredInput: Int? = null
    for (instruction in code.take(storeIndex)) {
        val precedingFilterInput = filteredInput
        filteredInput = null
        val reference = instruction.getReference<MethodReference>()
        if (reference != null && instruction.opcode in setOf(Opcode.INVOKE_STATIC, Opcode.INVOKE_STATIC_RANGE)) {
            // Customize-post-menu runs before contribution finalization. Its own filter replaces
            // the list but preserves which constructor parameter supplies it; arbitrary calls do not.
            filteredInput = if (reference.toString() ==
                "$POST_OPTIONS_FILTER_DESCRIPTOR->filter(Ljava/util/List;Ljava/util/Set;)Ljava/util/List;"
            ) origins[instruction.registersUsed.first()] else null
            continue
        }
        val destination = instruction as? OneRegisterInstruction ?: continue
        if (!instruction.opcode.setsRegister()) continue
        val origin = when {
            instruction.opcode in OBJECT_MOVE_OPCODES -> origins[(instruction as TwoRegisterInstruction).registerB]
            instruction.opcode == Opcode.MOVE_RESULT_OBJECT -> precedingFilterInput
            else -> null
        }
        origins.remove(destination.registerA)
        if (instruction.opcode.setsWideRegister()) origins.remove(destination.registerA + 1)
        if (origin != null) origins[destination.registerA] = origin
    }
    val store = code[storeIndex] as TwoRegisterInstruction
    val parameter = origins[store.registerA]
    if (origins[store.registerB] != 0 || parameter == null || parameter == 0) {
        throw PatchException("NewX post-options field is not initialized from a List parameter: $method")
    }
    return parameter
}

internal fun postOptionsListStoreIndex(method: Method, optionsField: FieldReference): Int =
    requireExactlyOne(
        "NewX post-options list store in $method",
        method.instructions.mapIndexedNotNull { index, instruction ->
            index.takeIf {
                instruction.opcode == Opcode.IPUT_OBJECT &&
                    instruction.getReference<FieldReference>()?.toString() == optionsField.toString()
            }
        },
    )

private data class PostOptionsFeedbackLookup(
    val callIndex: Int,
    val resultIndex: Int,
    val actionRegister: Int,
    val labelRegister: Int,
)

private fun postOptionsFeedbackLookups(
    method: Method,
    feedbackField: FieldReference,
    isMap: (String) -> Boolean,
): List<PostOptionsFeedbackLookup> {
    val code = method.implementation?.instructions?.toList() ?: return emptyList()
    return code.indices.mapNotNull { fieldIndex ->
        val read = code[fieldIndex] as? TwoRegisterInstruction ?: return@mapNotNull null
        if (read.opcode != Opcode.IGET_OBJECT ||
            code[fieldIndex].getReference<FieldReference>()?.toString() != feedbackField.toString()
        ) return@mapNotNull null
        val call = code.getOrNull(fieldIndex + 1) ?: return@mapNotNull null
        val reference = call.getReference<MethodReference>() ?: return@mapNotNull null
        if (call.opcode !in setOf(Opcode.INVOKE_INTERFACE, Opcode.INVOKE_INTERFACE_RANGE,
                Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_VIRTUAL_RANGE) ||
            reference.name != "get" || !isMap(reference.definingClass) ||
            reference.parameterTypes.map(CharSequence::toString) != listOf(OBJECT_DESCRIPTOR) ||
            reference.returnType != OBJECT_DESCRIPTOR
        ) return@mapNotNull null
        val arguments = call.registersUsed
        if (arguments.size != 2 || arguments[0] != read.registerA) return@mapNotNull null
        val result = code.getOrNull(fieldIndex + 2) as? OneRegisterInstruction ?: return@mapNotNull null
        if (result.opcode != Opcode.MOVE_RESULT_OBJECT) return@mapNotNull null
        PostOptionsFeedbackLookup(fieldIndex + 1, fieldIndex + 2, arguments[1], result.registerA)
    }
}

private fun injectLabelsAndIcons(contributions: List<PostOptionContribution>) {
    val state = requireExactlyOne("NewX post-options state", PostOptionsStateFingerprint.matchAll()) { it.originalMethod.toString() }
    val feedbackField = state.fieldForToStringLabel(", feedbackPrompts=")
    if (!isAssignableTo(feedbackField.type, "Ljava/util/Map;")) {
        throw PatchException("NewX post-options feedback prompts are not a Map: $feedbackField")
    }
    val isMap = { type: String -> isAssignableTo(type, "Ljava/util/Map;") }
    val renderer = requireExactlyOne(
        "NewX post-options label renderer",
        Fingerprint(
            filters = listOf(fieldAccess(opcode = Opcode.IGET_OBJECT, reference = feedbackField)),
            custom = { method, _ -> postOptionsFeedbackLookups(method, feedbackField, isMap).size == 1 },
        ).matchAll(),
    ) { it.originalMethod.toString() }
    val lookup = requireExactlyOne(
        "NewX post-options feedback lookup",
        postOptionsFeedbackLookups(renderer.method, feedbackField, isMap),
    )
    val postActionType = resolvedNewXInlineActionModels().postActionTypeDescriptor
    val row = requireAtMostOne(
        "NewX post-options row delegate",
        resolvePostOptionsRowDelegateCandidates(renderer.method, lookup, postActionType),
    )
    var inlineConsumer: PostOptionsRowIconConsumer? = null
    if (row != null) {
        injectDelegatedRowIcons(row, contributions)
    } else {
        inlineConsumer = try {
        resolveIconConsumer(
            method = renderer.method,
            startIndex = lookup.resultIndex + 1,
            requiredOpcode = { it == Opcode.INVOKE_STATIC || it == Opcode.INVOKE_STATIC_RANGE },
            label = "NewX inline post-options row icon consumer",
            matchCall = { index, call, reference, parameters, slots ->
                val provenLabelSlot = requireAtMostOne(
                    "NewX inline post-options label parameter in $reference",
                    parameters.indices.filter { slot ->
                        parameters[slot] == STRING_DESCRIPTOR &&
                            renderer.method.valueReachesOnSomePath(
                                lookup.resultIndex,
                                lookup.labelRegister,
                                index,
                                slots[slot],
                                allowCheckCast = true,
                            )
                    },
                )
                val actionOrigin = renderer.method.registerOriginAt(lookup.callIndex, lookup.actionRegister)
                    ?: throw PatchException(
                        "NewX post-options action v${lookup.actionRegister} has no single proven source at the feedback lookup",
                    )
                if (provenLabelSlot != null &&
                    renderer.method.originProvesRegister(actionOrigin, lookup.actionRegister, index, lookup.actionRegister)
                ) {
                    PostOptionsRowCallMatch(lookup.actionRegister, slots[provenLabelSlot], true)
                } else {
                    // 12.55.0-beta.01：列標籤在呼叫前才由 local 變數定稿（move-object），
                    // action 寄存器也在呼叫前被覆寫；先找一個到方法結尾都不再被引用的
                    // 寄存器，在 lookup 後把 action 搬過去，呼叫點再用它。
                    val labelSlot = provenLabelSlot ?: requireExactlyOne(
                        "NewX inline post-options label parameter in $reference",
                        parameters.indices.filter {
                            parameters[it] == STRING_DESCRIPTOR && hasObjectMoveOrigin(renderer.method, index, slots[it])
                        },
                    )
                    val stash = findFreeRegister(renderer.method, lookup.resultIndex + 1)
                        ?: return@resolveIconConsumer null
                    PostOptionsRowCallMatch(stash, slots[labelSlot], provenLabelSlot != null)
                }
            },
        )
        } catch (missing: PatchException) {
            // 12.57 把 icon 包進 wrapper：new-instance o1; invoke-direct o1.<init>(Lcom/x/icons/b;)V，
            // 再以 Lcom/x/xds/components/q1; 參數傳給列 composable。改在 wrapper 建構子呼叫點掛 hook。
            resolveWrappedIconConsumer(renderer.method, lookup) ?: throw missing
        }
        renderer.method.injectRowIconOverrides(inlineConsumer, contributions)
    }
    val consumer = inlineConsumer
    if (consumer != null && !consumer.labelFromLookup) {
        renderer.method.insertHook(
            index = consumer.index,
            excludedRegisters = listOf(consumer.labelRegister, consumer.actionRegister),
            relocateBranchTargets = true,
        ) {
            contributions.forEach { contribution ->
                invokeStatic(
                    methodReference("${contribution.handlerDescriptor}->$LABEL_FOR_SIGNATURE"),
                    consumer.actionRegister,
                    consumer.labelRegister,
                )
                moveResult(consumer.labelRegister, STRING_DESCRIPTOR)
            }
        }
        // 在 lookup 之後把 action 搬到一條到方法結尾都不再被引用的寄存器，
        // 供呼叫點的圖示與標籤 hook 使用（action 原本的寄存器很快就被覆寫）。
        renderer.method.insertHook(
            index = lookup.resultIndex + 1,
            excludedRegisters = listOf(lookup.actionRegister, lookup.labelRegister, consumer.actionRegister),
            relocateBranchTargets = true,
        ) {
            move(consumer.actionRegister, lookup.actionRegister, OBJECT_DESCRIPTOR)
        }
    } else {
        renderer.method.insertHook(
            index = lookup.resultIndex + 1,
            excludedRegisters = listOf(lookup.actionRegister, lookup.labelRegister),
            relocateBranchTargets = true,
        ) {
            contributions.forEach { contribution ->
                invokeStatic(
                    methodReference("${contribution.handlerDescriptor}->$LABEL_FOR_SIGNATURE"),
                    lookup.actionRegister,
                    lookup.labelRegister,
                )
                moveResult(lookup.labelRegister, STRING_DESCRIPTOR)
            }
        }
    }
}

private fun resolvePostOptionsRowDelegateCandidates(
    method: Method,
    lookup: PostOptionsFeedbackLookup,
    postActionType: String,
): List<MethodReference> {
    val code = method.instructions.toList()
    val actionOrigin = method.registerOriginAt(lookup.callIndex, lookup.actionRegister)
        ?: throw PatchException(
            "NewX post-options action v${lookup.actionRegister} has no single proven source at the feedback lookup",
        )
    return ((lookup.resultIndex + 1) until code.size).mapNotNull { index ->
        val call = code[index]
        if (call.opcode !in setOf(Opcode.INVOKE_STATIC, Opcode.INVOKE_STATIC_RANGE)) return@mapNotNull null
        val reference = call.getReference<MethodReference>() ?: return@mapNotNull null
        val parameters = reference.parameterTypes.map(CharSequence::toString)
        val slots = parameters.indices.map { call.argumentRegister(reference, it) ?: return@mapNotNull null }
        val hasActionSlot = requireAtMostOne(
            "NewX post-options row action slot in $reference",
            parameters.indices.filter { slot ->
                parameters[slot] == postActionType &&
                    method.originProvesRegister(actionOrigin, lookup.actionRegister, index, slots[slot])
            },
        ) != null
        val hasLabelSlot = requireAtMostOne(
            "NewX post-options row label slot in $reference",
            parameters.indices.filter { slot ->
                parameters[slot] == STRING_DESCRIPTOR &&
                    method.valueReachesOnSomePath(
                        lookup.resultIndex,
                        lookup.labelRegister,
                        index,
                        slots[slot],
                        allowCheckCast = true,
                    )
            },
        ) != null
        reference.takeIf { hasActionSlot && hasLabelSlot }
    }.distinctBy(MethodReference::toString)
}

private sealed interface RegisterOrigin {
    data class Definition(val index: Int) : RegisterOrigin
    data object Parameter : RegisterOrigin
}

private fun Method.registerOriginAt(index: Int, register: Int): RegisterOrigin? {
    val code = implementation?.instructions?.toList() ?: return null
    val definitions = code.indices.filter { definition ->
        definition < index &&
            code[definition].opcode != Opcode.CHECK_CAST &&
            code[definition].destinationRegisterOrNull() == register &&
            provesValueFromInstructionOnSourcePaths(definition, register, index, register)
    }.map { RegisterOrigin.Definition(it) }
    val parameter = if (register >= p0Register && provesParameterValue(index, register, register)) {
        listOf(RegisterOrigin.Parameter)
    } else {
        emptyList()
    }
    return (definitions + parameter).singleOrNull()
}

private fun Method.originProvesRegister(
    origin: RegisterOrigin,
    originRegister: Int,
    targetIndex: Int,
    targetRegister: Int,
): Boolean = when (origin) {
    is RegisterOrigin.Definition ->
        provesValueFromInstructionOnSourcePaths(origin.index, originRegister, targetIndex, targetRegister)
    RegisterOrigin.Parameter -> provesParameterValue(targetIndex, targetRegister, originRegister)
}

private data class PostOptionsRowCallMatch(
    val actionRegister: Int,
    val labelRegister: Int,
    val labelFromLookup: Boolean,
)

private data class PostOptionsRowIconConsumer(
    val index: Int,
    val reference: String,
    val iconRegister: Int,
    val iconType: String,
    val actionRegister: Int,
    val labelRegister: Int,
    val labelFromLookup: Boolean,
)

private fun resolveWrappedIconConsumer(
    method: Method,
    lookup: PostOptionsFeedbackLookup,
): PostOptionsRowIconConsumer? {
    val code = method.instructions.toList()
    val candidates = (lookup.resultIndex + 1 until code.size).mapNotNull { index ->
        val call = code[index]
        if (call.opcode != Opcode.INVOKE_DIRECT && call.opcode != Opcode.INVOKE_DIRECT_RANGE) return@mapNotNull null
        val reference = call.getReference<MethodReference>() ?: return@mapNotNull null
        if (reference.name != "<init>") return@mapNotNull null
        val parameters = reference.parameterTypes.map(CharSequence::toString)
        if (parameters.size != 1 || !parameters[0].startsWith("Lcom/x/icons/")) return@mapNotNull null
        val slot = call.argumentRegister(reference, 0) ?: return@mapNotNull null
        PostOptionsRowIconConsumer(
            index = index,
            reference = reference.toString(),
            iconRegister = slot,
            iconType = parameters[0],
            actionRegister = lookup.actionRegister,
            labelRegister = lookup.labelRegister,
            labelFromLookup = true,
        )
    }
    return requireAtMostOne("NewX wrapped post-options row icon consumer", candidates)
}

private fun resolveIconConsumer(
    method: Method,
    startIndex: Int = 0,
    requiredOpcode: (Opcode) -> Boolean,
    label: String,
    matchCall: (Int, Instruction, MethodReference, List<String>, List<Int>) -> PostOptionsRowCallMatch?,
): PostOptionsRowIconConsumer {
    val code = method.instructions.toList()
    val consumers = (startIndex until code.size).mapNotNull { index ->
        val call = code[index]
        if (!requiredOpcode(call.opcode)) return@mapNotNull null
        val reference = call.getReference<MethodReference>() ?: return@mapNotNull null
        val parameters = reference.parameterTypes.map(CharSequence::toString)
        val iconSlot = requireAtMostOne(
            "$label icon parameter in $reference",
            parameters.indices.filter { parameters[it].startsWith("Lcom/x/icons/") },
        ) ?: return@mapNotNull null
        val slots = parameters.indices.map { call.argumentRegister(reference, it) ?: return@mapNotNull null }
        val match = matchCall(index, call, reference, parameters, slots) ?: return@mapNotNull null
        val iconType = parameters[iconSlot]
        val iconRegister = slots[iconSlot]
        val rendersNativeIcon = code.take(index).withIndex().any { (loadIndex, load) ->
            load.opcode == Opcode.SGET_OBJECT && load.getReference<FieldReference>()?.type == iconType &&
                method.provesValueFromInstructionOnSourcePaths(
                    loadIndex, (load as OneRegisterInstruction).registerA, index, iconRegister,
                )
        }
        PostOptionsRowIconConsumer(
            index,
            reference.toString(),
            iconRegister,
            iconType,
            match.actionRegister,
            match.labelRegister,
            match.labelFromLookup,
        ).takeIf { rendersNativeIcon }
    }
    val consumer = requireExactlyOne("$label in $method", consumers)
    if (consumer.iconRegister > 255) {
        throw PatchException("$label icon v${consumer.iconRegister} is not byte-encodable")
    }
    return consumer
}

/** Register 在呼叫點是否由一個 object 搬移指令定稿（而非常數）。 */
private fun hasObjectMoveOrigin(method: Method, callIndex: Int, register: Int): Boolean {
    val origin = method.registerOriginAt(callIndex, register) as? RegisterOrigin.Definition ?: return false
    val instruction = method.implementation?.instructions?.toList()?.getOrNull(origin.index) ?: return false
    return instruction.opcode in OBJECT_MOVE_OPCODES
}

/** 找一條從 [from] 到方法結尾都不再被任何指令引用的參數寄存器（可安全暫存）。 */
private fun findFreeRegister(method: Method, from: Int): Int? {
    val code = method.implementation?.instructions?.toList() ?: return null
    val referenced = mutableSetOf<Int>()
    for (index in from until code.size) referenced += code[index].registersUsed
    val implementation = method.implementation!!
    val firstParameter = implementation.registerCount - method.numberOfParameterRegisters
    return ((implementation.registerCount - 1) downTo firstParameter).firstOrNull { it !in referenced }
}

private fun app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.injectRowIconOverrides(
    consumer: PostOptionsRowIconConsumer,
    contributions: List<PostOptionContribution>,
    explicitCheckRegister: Int? = null,
) {
    val iconFields = contributions.associateWith { resolveIconField(it.iconResourceName, consumer.iconType) }
    val call = instructions[consumer.index]
    insertHook(
        index = consumer.index,
        excludedRegisters = (call.registersUsed + consumer.actionRegister).distinct(),
        relocateBranchTargets = true,
    ) {
        val checkRegister = explicitCheckRegister ?: scratchRegister(app.crimera.bytecode.RegisterLimit.BYTE)
        contributions.forEachIndexed { index, contribution ->
            if (index > 0) label(iconContinuationLabel(index))
            invokeStatic(
                methodReference("${contribution.handlerDescriptor}->$USES_ICON_SIGNATURE"),
                consumer.actionRegister,
            )
            moveResult(checkRegister, "Z")
            ifEqz(
                checkRegister,
                if (index == contributions.lastIndex) Target.Original else Target.Local(iconContinuationLabel(index + 1)),
            )
            sget(consumer.iconRegister, iconFields.getValue(contribution))
        }
    }
}

private fun injectDelegatedRowIcons(row: MethodReference, contributions: List<PostOptionContribution>) {
    val owner = mutableClassDefBy(row.definingClass)
    val helper = owner.methods.singleOrNull { method ->
        method.name == row.name && method.returnType == row.returnType &&
            method.parameterTypes.map(CharSequence::toString) == row.parameterTypes.map(CharSequence::toString)
    } ?: throw PatchException("NewX post-options row helper was not found: $row")
    if (!AccessFlags.STATIC.isSet(helper.accessFlags) || helper.parameterTypes.isEmpty()) {
        throw PatchException("NewX post-options row helper is not a static action method: $helper")
    }
    val actionParameter = helper.implementation!!.registerCount - helper.numberOfParameterRegisters
    val consumer = resolveIconConsumer(
        method = helper,
        requiredOpcode = { it == Opcode.INVOKE_DIRECT || it == Opcode.INVOKE_DIRECT_RANGE },
        label = "NewX post-options row icon consumer",
        matchCall = { index, _, reference, parameters, slots ->
            if (reference.name != "<init>" || !reference.definingClass.startsWith("Lcom/x/ui/common/sheets/") ||
                STRING_DESCRIPTOR !in parameters
            ) null else {
                val actionSlot = requireAtMostOne(
                    "NewX post-options row action parameter in $reference",
                    parameters.indices.filter { slot ->
                        parameters[slot] == OBJECT_DESCRIPTOR && helper.provesParameterValue(index, slots[slot], actionParameter)
                    },
                ) ?: return@resolveIconConsumer null
                PostOptionsRowCallMatch(slots[actionSlot], -1, true)
            }
        },
    )
    val iconCheckRegister = helper.implementation!!.registerCount
    if (iconCheckRegister > 255) {
        throw PatchException("NewX post-options row icon check requires a byte-encodable register")
    }
    val sizeBefore = helper.instructions.size
    val preserved = helper.cloneParameters()
    val consumerIndex = consumer.index + (preserved.instructions.size - sizeBefore)
    val call = preserved.instructions.getOrNull(consumerIndex)
    if (call == null || call.getReference<MethodReference>()?.toString() != consumer.reference) {
        throw PatchException("NewX post-options row icon consumer moved during parameter preservation: $row")
    }
    preserved.injectRowIconOverrides(consumer.copy(index = consumerIndex), contributions, explicitCheckRegister = iconCheckRegister)
}

/** Name of the label that starts the icon check of the contribution at [index]. */
private fun iconContinuationLabel(index: Int): String = "piko_newx_post_option_icon_$index"

private fun injectActionHandlers(contributions: List<PostOptionContribution>) {
    val presenter = requireExactlyOne("NewX post-options presenter", PostOptionsPresenterFingerprint.matchAll())
    val eventHandlerClass =
        requireExactlyOne(
            "NewX post-options event handler class",
            Fingerprint(
                name = "<init>",
                returnType = "V",
                // The constructor stores the presenter in its field, which the instruction index finds.
                filters = listOf(fieldAccess(opcode = Opcode.IPUT_OBJECT, type = presenter.originalClassDef.type)),
                custom = { method, classDef ->
                    val parameters = method.parameterDescriptors()
                    parameters.firstOrNull() == presenter.originalClassDef.type &&
                        parameters.drop(1).all(String::isObjectDescriptor) &&
                        "Lkotlin/jvm/functions/Function1;" in classDef.interfaces &&
                        classDef.methods.any { candidate ->
                            candidate.parameterDescriptors() == listOf(OBJECT_DESCRIPTOR) &&
                                candidate.returnType == OBJECT_DESCRIPTOR &&
                                candidate.implementation?.instructions?.any { instruction ->
                                    instruction.getReference<MethodReference>()?.isEnumOrdinal() == true
                                } == true
                        }
                },
            ).matchAll(),
        )
    val eventHandler =
        requireExactlyOne(
            "NewX post-options event handler",
            Fingerprint(
                classFingerprint = Fingerprint(definingClass = eventHandlerClass.originalClassDef.type),
                parameters = listOf("Ljava/lang/Object;"),
                returnType = "Ljava/lang/Object;",
            ).matchAll(),
        )
    val presenterField =
        eventHandler.originalClassDef.fields.singleOrNull { it.type == presenter.originalClassDef.type }
            ?: throw PatchException("NewX post-options event handler has no unique presenter field")

    val ordinalCandidates = eventHandler.method.instructions.withIndex().filter { (_, instruction) ->
        val methodRef = instruction.getReference<MethodReference>() ?: return@filter false
        instruction.opcode == Opcode.INVOKE_VIRTUAL &&
            methodRef.isEnumOrdinal() &&
            instruction.registersUsed.size == 1
    }
    if (ordinalCandidates.size != 1) {
        throw PatchException(
            "Expected one NewX confirmed post-option Enum.ordinal, found " +
                "${ordinalCandidates.size}: ${ordinalCandidates.joinToString()}",
        )
    }
    val ordinalIndex = ordinalCandidates.single().index
    val ordinalInstruction = eventHandler.method.instructions[ordinalIndex]
    val clickActionRegister = ordinalInstruction.registersUsed.singleOrNull()
        ?: throw PatchException("NewX confirmed post-option action has no register")
    val unitField = resolveKotlinUnitField()
    val handler = eventHandler.method
    val receiverRegister = handler.p0Register

    handler.insertHook(
        index = ordinalIndex,
        excludedRegisters = listOf(clickActionRegister),
        // A branch that lands on the action dispatch must run the check too, or the custom
        // options fall through to the original handler and do nothing.
        relocateBranchTargets = true,
    ) {
        // One dead register carries the presenter, the Boolean result and the Unit return value.
        val checkRegister = scratchRegister()
        contributions.forEachIndexed { index, contribution ->
            if (index > 0) label(actionContinuationLabel(index))
            move(checkRegister, receiverRegister, OBJECT_DESCRIPTOR)
            iget(checkRegister, checkRegister, presenterField)
            invokeStatic(
                methodReference("${contribution.handlerDescriptor}->$HANDLE_OPTION_ACTION_SIGNATURE"),
                checkRegister,
                clickActionRegister,
            )
            moveResult(checkRegister, "Z")
            ifEqz(
                checkRegister,
                if (index == contributions.lastIndex) {
                    Target.Original
                } else {
                    Target.Local(actionContinuationLabel(index + 1))
                },
            )
            sget(checkRegister, unitField)
            returnObject(checkRegister)
        }
    }
}

private fun MethodReference.isEnumOrdinal(): Boolean =
    definingClass == "Ljava/lang/Enum;" && name == "ordinal" && parameterTypes.isEmpty() && returnType == "I"

/** Name of the label that starts the action check of the contribution at [index]. */
private fun actionContinuationLabel(index: Int): String = "piko_newx_post_option_action_$index"

private fun resolveIconField(resourceName: String, iconType: String): FieldReference {
    val drawableId = resourceId(ResourceType.DRAWABLE, resourceName)
    val fields =
        Fingerprint(
            name = "<clinit>",
            returnType = "V",
            parameters = emptyList(),
            filters = listOf(literal(drawableId)),
        ).matchAll().mapNotNull { match ->
            val literalIndex = match.instructionMatches.single().index
            val fieldCandidates = match.method.instructions
                .drop(literalIndex + 1)
                .take(ICON_FIELD_INITIALIZATION_WINDOW)
                .mapNotNull { instruction ->
                    if (instruction.opcode != Opcode.SPUT_OBJECT) return@mapNotNull null
                    instruction.getReference<FieldReference>()?.takeIf { field -> field.type == iconType }
                }
            if (fieldCandidates.size != 1) {
                throw PatchException(
                    "Expected one $resourceName icon field after resource literal, found " +
                        "${fieldCandidates.size}: ${fieldCandidates.joinToString()}",
                )
            }
            fieldCandidates.single()
        }.distinctBy(FieldReference::toString)
    return requireExactlyOne("NewX $resourceName icon field", fields)
}

private fun resolveKotlinUnitField(): FieldReference {
    val unitClass = classDefByOrNull("Lkotlin/Unit;")
        ?: throw PatchException("Kotlin Unit class was not found")
    return requireExactlyOne(
        "Kotlin Unit singleton field",
        unitClass.fields.filter { AccessFlags.STATIC.isSet(it.accessFlags) && it.type == "Lkotlin/Unit;" },
    )
}
