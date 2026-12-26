import { useQuery } from '@tanstack/react-query';
import { useMemo } from 'react';
import { queries } from '../api/queries';
import type { CutText, MissingContent, RunStep, StepContent } from '../api/types';
import { Loaded } from '../components/Card';
import { Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { duration, Moment, Money, plural } from '../components/values';
import { Changes } from '../diff/Changes';
import { readPatch } from '../diff/patch';
import styles from './Runs.module.css';

/** The kinds of step that have content of their own, which is read when the step is opened. */
export function hasContent(step: RunStep): boolean {
  return step.kind !== 'CONTEXT' && step.refusal === null;
}

export const KINDS: Record<RunStep['kind'], string> = {
  CONTEXT: 'Context',
  MODEL: 'Model call',
  TOOL: 'Tool call',
  POLICY: 'Policy',
  ARTIFACT: 'Result',
};

/** The selected step: what the list says about it, and its content, which only an opened step asks for. */
export function StepDetail({ run, step, steps }: { run: string; step: RunStep; steps: RunStep[] }) {
  return (
    <div className={ui.stack}>
      <div className={ui.row}>
        <h3>
          {KINDS[step.kind]}: <Untrusted text={step.name} />
        </h3>
        <Status kind="step" value={step.outcome} />
      </div>
      <p className={ui.muted}>
        <Moment at={step.at} />
        {step.offsetMillis !== null && `, ${duration(step.offsetMillis / 1000)} into the attempt`}
      </p>
      <Figures step={step} steps={steps} />
      {hasContent(step) && <Content key={step.id} run={run} step={step} />}
    </div>
  );
}

function Figures({ step, steps }: { step: RunStep; steps: RunStep[] }) {
  const { model, tool, refusal, context, artifact } = step;
  return (
    <>
      {model !== null && (
        <p>
          {model.models.join(', ')} · {model.inputTokens} tokens in ({model.cacheReadTokens} from the cache) and{' '}
          {model.outputTokens} out ·{' '}
          <Money cost={{ usd: model.costUsd, complete: model.costComplete }} none="" />
          {model.shortened && ' · the conversation was shortened'}
        </p>
      )}
      {tool !== null && (
        <>
          {tool.reason !== null && (
            <p className={ui.notice}>
              Denied: <Untrusted text={tool.reason} />
            </p>
          )}
          <p>
            {tool.argumentsSize} bytes of arguments
            {tool.resultSize !== null && `, ${String(tool.resultSize)} bytes of result`}
            {tool.durationMillis !== null && `, took ${duration(tool.durationMillis / 1000)}`}
          </p>
        </>
      )}
      {refusal !== null && (
        <>
          <p className={ui.notice}>
            The sandbox refused a request to <Untrusted text={`${refusal.host}:${String(refusal.port)}`} />:{' '}
            <Untrusted text={refusal.reason} />
          </p>
          <p>
            {refusal.toolStepId === null
              ? 'Which tool call caused it is not known.'
              : `Caused by the call of ${steps.find(({ id }) => id === refusal.toolStepId)?.name ?? 'a tool'}.`}
          </p>
        </>
      )}
      {context !== null && (
        <>
          {context.reason !== null ? (
            <p>
              Nothing was given: <Untrusted text={context.reason} />
            </p>
          ) : (
            <p>
              About {context.estimatedTokens} tokens from commit <span className={ui.code}>{context.commit}</span>,{' '}
              {plural(context.parts.length, 'part')}.
            </p>
          )}
          <ul className={ui.list} aria-label="Parts of the context pack">
            {context.parts.map((part) => (
              <li key={part.path} className={ui.row}>
                <span className={ui.code}>
                  <Untrusted text={part.path} />
                </span>
                <span className={ui.muted}>
                  {part.size} bytes, {part.inclusion.toLowerCase()}
                </span>
              </li>
            ))}
          </ul>
        </>
      )}
      {artifact !== null && (
        <p>
          {artifact.type}, version {artifact.version}, {artifact.size} bytes, SHA-256{' '}
          <span className={ui.code}>{artifact.sha256}</span>
        </p>
      )}
    </>
  );
}

function Content({ run, step }: { run: string; step: RunStep }) {
  const content = useQuery(queries.runStep(run, step.kind, step.id));
  return (
    <Loaded query={content}>{(data) => <Shown content={data} artifact={step.artifact?.type ?? null} />}</Loaded>
  );
}

function why(missing: MissingContent): string {
  switch (missing.reason) {
    case 'EXPIRED':
      return 'The content was deleted after its retention.';
    case 'OMITTED':
      return `The content was left out: ${missing.detail ?? 'for a reason that was not kept'}.`;
    case 'NOT_SENT':
      return 'The content is not recorded: no model call has sent the result yet.';
    default:
      return 'The content was not recorded.';
  }
}

function Shown({ content, artifact }: { content: StepContent; artifact: string | null }) {
  return (
    <>
      {content.missing !== null && (
        <p>
          <Missing why={why(content.missing)} />
        </p>
      )}
      <Part title="System prompt" text={content.system} />
      {content.turns?.map((turn, index) => (
        <Part
          key={index}
          title={turn.kind === 'user' ? 'Sent to the model' : turn.error ? 'Error of a tool' : 'Output of a tool'}
          text={turn.text}
        />
      ))}
      <Part title="Summary of the reasoning" text={content.reasoning} />
      <Part title="Answer" text={content.text} />
      {content.toolCalls?.map((call) => (
        <Part key={call.id} title={`Asked for ${call.name}`} text={call.arguments} />
      ))}
      <Part title="Arguments" text={content.arguments} />
      {content.result !== null && (
        <Part title={content.result.error ? 'Result, an error' : 'Result'} text={content.result.text} />
      )}
      {content.resultMissing !== null && (
        <p>
          <Missing why={why(content.resultMissing)} />
        </p>
      )}
      {content.artifact !== null && <Artifact text={content.artifact} type={artifact} />}
    </>
  );
}

/** A patch is shown as one; what is not understood as one, or was cut, is shown as text. */
function Artifact({ text, type }: { text: CutText; type: string | null }) {
  const files = useMemo(() => {
    if (text.cut || type === null || !type.endsWith('change-set')) {
      return null;
    }
    try {
      return readPatch(text.text);
    } catch {
      return null;
    }
  }, [text, type]);
  return files === null ? <Part title="Report or change" text={text} /> : <Changes files={files} />;
}

function Part({ title, text }: { title: string; text: CutText | null }) {
  if (text === null) {
    return null;
  }
  return (
    <figure className={styles.detail}>
      <figcaption className={ui.muted}>
        <Untrusted text={title} />
      </figcaption>
      {/* A long text scrolls, which the keyboard reaches only with the focus. */}
      {/* eslint-disable-next-line jsx-a11y/no-noninteractive-tabindex */}
      <pre className={styles.content} tabIndex={0}>
        <Untrusted text={text.text} />
      </pre>
      {text.cut && (
        <p className={ui.muted}>
          Only the first {text.text.length} of {text.length} characters are shown. The rest was left out.
        </p>
      )}
    </figure>
  );
}
