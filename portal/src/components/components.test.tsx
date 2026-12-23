import { render, screen } from '@testing-library/react';
import { describe as group, expect, it } from 'vitest';
import { ApiProblem } from '../api/client';
import { Problem } from './Problem';
import { describe, Status, Tier, WORK_ITEM_STATUSES } from './Status';
import { hasInvisible, reveal } from './text';
import { OutsideLink, Untrusted, Words } from './Untrusted';
import { elapsed, Money, usd } from './values';

// The Java enum itself: a status that is added there needs words here.
import statuses from '../../../asf-work-management/asf-work-management-core/src/main/java/dev/asf/workmanagement/core/domain/model/WorkItemStatus.java?raw';

group('a status', () => {
  it('has words and a colour for each one that a work item can have', () => {
    const names = /enum WorkItemStatus \{([^}]*)\}/.exec(statuses)?.[1]?.match(/[A-Z_]+/g) ?? [];
    expect(names.length).toBeGreaterThan(8);
    expect([...WORK_ITEM_STATUSES].sort()).toEqual([...names].sort());
    for (const name of names) {
      expect(describe('workItem', name).words).not.toBe(name);
    }
  });

  it('is amber only for what waits for a person', () => {
    expect(WORK_ITEM_STATUSES.filter((name) => describe('workItem', name).tone === 'amber').sort()).toEqual([
      'AWAITING_APPROVAL',
      'BLOCKED',
      'IN_REVIEW',
    ]);
  });

  it('is shown by its name, in grey, if only a newer server knows it', () => {
    render(<Status kind="workItem" value="ON_FIRE" />);
    expect(screen.getByText('ON_FIRE')).toHaveAttribute('data-tone', 'neutral');
    expect(describe('workItem', 'constructor')).toEqual({ words: 'constructor', tone: 'neutral' });
  });
});

group('a missing value', () => {
  it('is never shown as zero', () => {
    render(
      <>
        <Tier tier={null} />
        <Money cost={null} none="No cost yet" />
        <p>
          <Money cost={{ usd: 1.5, complete: false }} none="" />
        </p>
      </>,
    );
    expect(screen.getByText('Tier not assessed')).toBeVisible();
    expect(screen.getByText('No cost yet')).toBeVisible();
    expect(screen.getByText(/at least \$1\.50/)).toHaveTextContent('incomplete: a model had no known price');
    expect(document.body.textContent).not.toContain('$0');
  });

  it('does not round a small cost to nothing', () => {
    expect(usd(0.0012)).toBe('$0.0012');
    expect(usd(0)).toBe('$0.00');
    expect(usd(12.345)).toBe('$12.35');
  });
});

group('untrusted text', () => {
  it('shows scripts and images as text', () => {
    const text = '<script>alert(1)</script><img src="https://evil.example/x.png" onerror="alert(1)">';
    const { container } = render(<Words text={text} agent="tester" />);
    expect(container.querySelector('script, img')).toBeNull();
    expect(container).toHaveTextContent(text);
    expect(screen.getByText('In the words of the agent “tester”')).toBeVisible();
  });

  it('shows what cannot be seen as visible marks', () => {
    const hidden = 'a\u202eb\u200bc\u0000d\u2066e\ufefff\u00adg\u{e0041}h\u3164i';
    const { container } = render(<Untrusted text={hidden} />);
    expect(container.textContent).toBe(
      'a[U+202E]b[U+200B]c[U+0000]d[U+2066]e[U+FEFF]f[U+00AD]g[U+E0041]h[U+3164]i',
    );
    expect(container.querySelectorAll('mark')).toHaveLength(8);
    expect(reveal(hidden)).toBe(container.textContent);
  });

  it('leaves ordinary text of any language as it is', () => {
    for (const text of ['Tab\tand\nline', 'Größe, čeština, עברית, العربية, 日本語', '⚠️ 1 € − “quoted”']) {
      expect(reveal(text)).toBe(text);
      expect(hasInvisible(text)).toBe(false);
    }
  });

  it('links only over https', () => {
    render(
      <>
        <OutsideLink url="https://github.com/acme/pr/pull/1">good</OutsideLink>
        <OutsideLink url="javascript:alert(1)">bad</OutsideLink>
        <OutsideLink url="http://github.com/">plain</OutsideLink>
      </>,
    );
    expect(screen.getAllByRole('link')).toHaveLength(1);
    expect(screen.getByRole('link')).toHaveAttribute('rel', 'noreferrer noopener');
  });
});

group('a problem', () => {
  it('is shown in the words of the API, as text', () => {
    render(<Problem error={new ApiProblem(409, 'The work item is DONE <b>')} doing="Not sent." />);
    expect(screen.getByRole('alert')).toHaveTextContent('Not sent. The work item is DONE <b>');
  });
});

it('says how long something waits', () => {
  const now = Date.parse('2026-12-15T12:00:00Z');
  expect(elapsed('2026-12-15T11:59:30Z', now)).toBe('0 min');
  expect(elapsed('2026-12-15T09:00:00Z', now)).toBe('3 h');
  expect(elapsed('2026-12-12T09:00:00Z', now)).toBe('3 d');
});
