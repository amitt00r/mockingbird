import { act, renderHook, waitFor } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { setDeviceId } from '../mediaDevices';
import { USB_MIC, installFakeAudioContext, installFakeMedia, BUILT_IN_MIC } from '../test/fakeMedia';
import { useMicLevel } from './useMicLevel';

describe('useMicLevel', () => {
  it('opens the remembered microphone exactly and follows a new choice', async () => {
    const media = installFakeMedia();
    installFakeAudioContext();
    setDeviceId('audioinput', USB_MIC.deviceId);
    renderHook(() => useMicLevel(true));
    await waitFor(() => expect(media.live('audio').map((s) => s.device.deviceId)).toEqual([USB_MIC.deviceId]));
    expect(media.getUserMedia).toHaveBeenCalledWith({ audio: { deviceId: { exact: USB_MIC.deviceId } }, video: false });

    act(() => setDeviceId('audioinput', BUILT_IN_MIC.deviceId));
    await waitFor(() => expect(media.live('audio').map((s) => s.device.deviceId)).toEqual([BUILT_IN_MIC.deviceId]));
  });

  it('shows the input level while you speak and drops back in silence', async () => {
    installFakeMedia();
    const audio = installFakeAudioContext();
    const { result } = renderHook(() => useMicLevel(true));
    await waitFor(() => expect(audio.contexts).toHaveLength(1));
    expect(result.current.level).toBe(0);

    audio.setLevel(0.1); // normal speech
    await waitFor(() => expect(result.current.level).toBeGreaterThan(0.3));
    audio.setLevel(0);
    await waitFor(() => expect(result.current.level).toBe(0), { timeout: 3000 }); // falls back gently
  });

  it('releases the microphone when disabled (on Join)', async () => {
    const media = installFakeMedia();
    const audio = installFakeAudioContext();
    const { rerender } = renderHook(({ on }) => useMicLevel(on), { initialProps: { on: true } });
    await waitFor(() => expect(media.live('audio')).toHaveLength(1));
    rerender({ on: false });
    expect(media.live('audio')).toHaveLength(0);
    expect(audio.contexts[0].closed).toBe(true);
  });

  it('reports a denied permission', async () => {
    installFakeMedia({ denied: true });
    installFakeAudioContext();
    const { result } = renderHook(() => useMicLevel(true));
    await waitFor(() => expect(result.current.error).toBe('Microphone permission was denied.'));
  });
});
