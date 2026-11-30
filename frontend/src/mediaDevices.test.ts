import { describe, expect, it } from 'vitest';
import { availableDeviceId, getDeviceId, setDeviceId } from './mediaDevices';
import { USB_CAMERA, USB_MIC, installFakeMedia } from './test/fakeMedia';

describe('remembered devices', () => {
  it('defaults to the system device', () => {
    expect(getDeviceId('videoinput')).toBe('');
    expect(getDeviceId('audioinput')).toBe('');
  });

  it('remembers camera and microphone separately in localStorage', () => {
    setDeviceId('videoinput', USB_CAMERA.deviceId);
    setDeviceId('audioinput', USB_MIC.deviceId);
    expect(localStorage.getItem('device:camera')).toBe(USB_CAMERA.deviceId);
    expect(localStorage.getItem('device:microphone')).toBe(USB_MIC.deviceId);
    expect(getDeviceId('videoinput')).toBe(USB_CAMERA.deviceId);
  });

  it('forgets the choice when set back to the default', () => {
    setDeviceId('videoinput', USB_CAMERA.deviceId);
    setDeviceId('videoinput', '');
    expect(localStorage.getItem('device:camera')).toBeNull();
  });

  it('uses the remembered device only while it is connected', async () => {
    const media = installFakeMedia();
    setDeviceId('audioinput', USB_MIC.deviceId);
    expect(await availableDeviceId('audioinput')).toBe(USB_MIC.deviceId);
    media.unplug(USB_MIC.deviceId);
    expect(await availableDeviceId('audioinput')).toBe('');
    expect(getDeviceId('audioinput')).toBe(USB_MIC.deviceId); // kept for when it is plugged back in
  });
});
