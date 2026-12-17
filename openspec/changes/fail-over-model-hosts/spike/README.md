# Spike: model hosts

Answers tasks 1.2 and 1.3 of this change with **real, billed calls** to the hosts you name.

Set the credentials of those hosts in your shell:

| Host | Environment | Default model |
| --- | --- | --- |
| `anthropic` | `ANTHROPIC_API_KEY`, or an `ant auth login` profile; unset `ANTHROPIC_BASE_URL` unless you mean it | `claude-opus-5-5` |
| `bedrock-mantle` | AWS credentials or `AWS_BEARER_TOKEN_BEDROCK`, and `AWS_REGION` | `anthropic.claude-opus-5-5` |
| `bedrock-runtime` | the same | `global.anthropic.claude-opus-5-5` |
| `vertex` | `gcloud auth application-default login`, `CLOUD_ML_REGION` (such as `global`), `ANTHROPIC_VERTEX_PROJECT_ID` | `claude-opus-5-5` |

`SPIKE_MODEL_<HOST>`, such as `SPIKE_MODEL_BEDROCK_MANTLE`, names another model.

From the repository root, with `JAVA_HOME` on JDK 25:

```bash
./mvnw -f openspec/changes/fail-over-model-hosts/spike/pom.xml compile exec:java -Dexec.args="anthropic bedrock-mantle bedrock-runtime vertex"
```

The answers are printed and written to `spike-results.md` in the folder you run from. Error messages can name your cloud account or project: read the file before you copy it into `design.md` or commit it.

With all four hosts it makes at most 48 calls. Most are very short; the output of each is capped at 4,000 tokens.
