package dev.asf.platform.observability;

import io.opentelemetry.api.common.AttributeKey;

/** The names that all processes use, so that their spans can be searched for together. */
public final class Telemetry {

    /** The name of the tracer of the factory. */
    public static final String SCOPE = "dev.asf";

    public static final AttributeKey<String> WORK_ITEM_ID = AttributeKey.stringKey("asf.work_item.id");
    public static final AttributeKey<String> RUN_ID = AttributeKey.stringKey("asf.run.id");
    public static final AttributeKey<String> RUN_ATTEMPT = AttributeKey.stringKey("asf.run.attempt");
    public static final AttributeKey<String> STAGE = AttributeKey.stringKey("asf.stage");
    public static final AttributeKey<String> AGENT_ROLE = AttributeKey.stringKey("asf.agent.role");
    public static final AttributeKey<String> RUN_STATUS = AttributeKey.stringKey("asf.run.status");
    public static final AttributeKey<String> ATTEMPT_OUTCOME = AttributeKey.stringKey("asf.run.attempt.outcome");

    /** Tool and command spans carry sizes, never what was passed or returned. */
    public static final AttributeKey<String> TOOL_NAME = AttributeKey.stringKey("gen_ai.tool.name");

    public static final AttributeKey<Long> ARGUMENTS_SIZE = AttributeKey.longKey("asf.tool.arguments.size");
    public static final AttributeKey<Long> RESULT_SIZE = AttributeKey.longKey("asf.tool.result.size");
    public static final AttributeKey<Boolean> TOOL_ERROR = AttributeKey.booleanKey("asf.tool.error");
    public static final AttributeKey<Long> EXIT_CODE = AttributeKey.longKey("process.exit.code");
    public static final AttributeKey<Long> OUTPUT_SIZE = AttributeKey.longKey("asf.command.output.size");

    /** The OpenTelemetry GenAI conventions, without those for prompts and completions. */
    public static final AttributeKey<String> MODEL = AttributeKey.stringKey("gen_ai.response.model");

    public static final AttributeKey<String> REQUEST_MODEL = AttributeKey.stringKey("gen_ai.request.model");
    public static final AttributeKey<String> OPERATION = AttributeKey.stringKey("gen_ai.operation.name");
    public static final AttributeKey<String> PROVIDER = AttributeKey.stringKey("gen_ai.provider.name");

    public static final AttributeKey<Long> INPUT_TOKENS = AttributeKey.longKey("gen_ai.usage.input_tokens");
    public static final AttributeKey<Long> OUTPUT_TOKENS = AttributeKey.longKey("gen_ai.usage.output_tokens");
    public static final AttributeKey<Double> COST_USD = AttributeKey.doubleKey("asf.model.cost_usd");

    public static final String RUN_SPAN = "run";
    public static final String ATTEMPT_SPAN = "attempt";
    public static final String CLAIM_SPAN = "claim run";
    public static final String REPORT_SPAN = "report result";
    public static final String AGENT_SPAN = "agent loop";
    public static final String MODEL_CALL_SPAN = "model call";
    public static final String TOOL_CALL_SPAN = "tool call";
    public static final String CLAUDE_SPAN = "chat";
    public static final String COMMAND_SPAN = "sandbox command";
    public static final String TRANSITION_SPAN = "workflow transition";
    public static final String DELIVERY_SPAN = "deliver change";
    public static final String PULL_REQUEST_SPAN = "check pull request";

    private Telemetry() {}
}
