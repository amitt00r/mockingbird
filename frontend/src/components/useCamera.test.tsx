import { act, renderHook, waitFor } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { setDeviceId } from '../mediaDevices';
import { USB_CAMERA, installFakeMedia, BUILT_IN_CAMERA, type FakeStream } from '../test/fakeMedia';
import { useCamera } from './useCamera';

const deviceOf = (stream: MediaStream | null) => (stream as unknown as FakeStream | null)?.device.deviceId;

describe('useCamera', () => {
  it('opens the default camera when none is chosen', async () => {
    const media = installFakeMedia();
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(deviceOf(result.current.stream)).toBe(BUILT_IN_CAMERA.deviceId));
    expect(media.getUserMedia.mock.calls[0][0].video).not.toHaveProperty('deviceId');
  });

  it('opens the remembered camera exactly, not as a mere preference', async () => {
    const media = installFakeMedia();
    setDeviceId('videoinput', USB_CAMERA.deviceId);
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(deviceOf(result.current.stream)).toBe(USB_CAMERA.deviceId));
    expect(media.getUserMedia).toHaveBeenCalledWith(expect.objectContaining({
      video: expect.objectContaining({ deviceId: { exact: USB_CAMERA.deviceId } }),
    }));
    expect(result.current.notice).toBeNull();
  });

  it('switches the preview to a newly chosen camera and stops the old one', async () => {
    const media = installFakeMedia();
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(deviceOf(result.current.stream)).toBe(BUILT_IN_CAMERA.deviceId));
    const builtIn = result.current.stream as unknown as FakeStream;

    act(() => setDeviceId('videoinput', USB_CAMERA.deviceId));

    await waitFor(() => expect(deviceOf(result.current.stream)).toBe(USB_CAMERA.deviceId));
    expect(builtIn.tracks[0].readyState).toBe('ended');
    expect(media.live('video').map((s) => s.device.deviceId)).toEqual([USB_CAMERA.deviceId]);

    act(() => setDeviceId('videoinput', BUILT_IN_CAMERA.deviceId));
    await waitFor(() => expect(deviceOf(result.current.stream)).toBe(BUILT_IN_CAMERA.deviceId));
    expect(media.live('video').map((s) => s.device.deviceId)).toEqual([BUILT_IN_CAMERA.deviceId]);
  });

  it('falls back to the default camera with a notice when the chosen one cannot be opened', async () => {
    installFakeMedia({ broken: [USB_CAMERA.deviceId] });
    setDeviceId('videoinput', USB_CAMERA.deviceId);
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(deviceOf(result.current.stream)).toBe(BUILT_IN_CAMERA.deviceId));
    expect(result.current.notice).toMatch(/NotReadableError/);
  });

  it('falls back to the default camera when the chosen one is unplugged', async () => {
    const media = installFakeMedia();
    media.unplug(USB_CAMERA.deviceId);
    setDeviceId('videoinput', USB_CAMERA.deviceId);
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(deviceOf(result.current.stream)).toBe(BUILT_IN_CAMERA.deviceId));
    expect(result.current.notice).toMatch(/OverconstrainedError/);
  });

  it('reports a denied permission without trying another camera', async () => {
    const media = installFakeMedia({ denied: true });
    setDeviceId('videoinput', USB_CAMERA.deviceId);
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(result.current.error).toBe('Camera permission was denied.'));
    expect(media.getUserMedia).toHaveBeenCalledTimes(1);
    expect(result.current.stream).toBeNull();
  });

  it('releases the camera when turned off or unmounted', async () => {
    const media = installFakeMedia();
    const { result, rerender, unmount } = renderHook(({ on }) => useCamera(on), { initialProps: { on: true } });
    await waitFor(() => expect(result.current.stream).not.toBeNull());
    rerender({ on: false });
    expect(result.current.stream).toBeNull();
    expect(media.live('video')).toHaveLength(0);
    rerender({ on: true });
    await waitFor(() => expect(result.current.stream).not.toBeNull());
    unmount();
    expect(media.live('video')).toHaveLength(0);
  });
});
