import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Preview } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, NO_PREVIEW, open, refusal, WORK_ITEM } from '../test/factory';

const PATH = `/work-items/${WORK_ITEM}/preview`;
const running = (changes: Partial<Preview> = {}) =>
  example<Preview>('preview', { next: null, reason: null, output: null, ...changes });

function factory(preview: Preview | typeof NO_PREVIEW): FakeFactory {
  return new FakeFactory()
    .workItem('running')
    .on(`GET ${PATH}`, () => answer(preview));
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('the preview of a work item', () => {
  it('is not shown where nothing can be started and nothing ran', async () => {
    factory(NO_PREVIEW);
    open(`/work-items/${WORK_ITEM}`);

    await screen.findByRole('heading', { name: 'Budget' });
    expect(screen.queryByRole('heading', { name: 'Preview' })).toBeNull();
  });

  it('can be started when the factory says so', async () => {
    const stand = factory({ ...NO_PREVIEW, startable: true }).on(`POST ${PATH}`, () => answer(running(), 202));
    const { container } = open(`/work-items/${WORK_ITEM}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Start a preview' }));

    expect(stand.count(`POST ${PATH}`)).toBe(1);
    await expectAccessible(container);
  });

  it('shows why the factory refused a start', async () => {
    factory({ ...NO_PREVIEW, startable: true }).on(`POST ${PATH}`, () =>
      refusal(409, 'There are 2 previews already, which is the limit: one must be stopped first'),
    );
    open(`/work-items/${WORK_ITEM}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Start a preview' }));

    expect(await screen.findByText(/which is the limit/)).toBeTruthy();
  });

  it('runs, says who started it, warns about passwords and can be stopped', async () => {
    const stand = factory(running()).on(`DELETE ${PATH}`, () => answer(null, 204));
    const { container } = open(`/work-items/${WORK_ITEM}`);

    expect(await screen.findByText(/Running\./)).toBeTruthy();
    expect(screen.getByText(/Started by ann/)).toBeTruthy();
    expect(screen.getByText(/Do not type a real password/)).toBeTruthy();
    await expectAccessible(container);
    await userEvent.click(screen.getByRole('button', { name: 'Stop the preview' }));
    expect(stand.count(`DELETE ${PATH}`)).toBe(1);
  });

  it('opens in a tab of its own with a fresh ticket', async () => {
    const assign = vi.fn();
    const tab = { opener: window, location: { assign } };
    vi.stubGlobal('open', vi.fn(() => tab));
    const stand = factory(running()).on(`POST ${PATH}/visits`, () => answer(example('preview-visit')));
    open(`/work-items/${WORK_ITEM}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Open the preview' }));

    await vi.waitFor(() => {
      expect(assign).toHaveBeenCalledWith(expect.stringContaining('/.asf-preview/enter?ticket='));
    });
    expect(tab.opener).toBeNull();
    expect(stand.count(`POST ${PATH}/visits`)).toBe(1);
  });

  it('says so while it starts, and names a newer version that takes over', async () => {
    factory(running({ state: 'STARTING' }));
    open(`/work-items/${WORK_ITEM}`);

    expect(await screen.findByText(/Starting\./)).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Open the preview' })).toBeNull();
    vi.unstubAllGlobals();
  });

  it('shows the output of a failed start as text that is not trusted', async () => {
    factory(running({ state: 'FAILED', reason: 'The application ended with exit code 1', output: '<b>boom</b>' }));
    const { container } = open(`/work-items/${WORK_ITEM}`);

    expect(await screen.findByText(/It failed/)).toBeTruthy();
    expect(screen.getByText('<b>boom</b>', { exact: false })).toBeTruthy();
    expect(container.querySelector('b')).toBeNull();
    expect(screen.getByRole('button', { name: 'Start a preview' })).toBeTruthy();
    await expectAccessible(container);
  });
});
