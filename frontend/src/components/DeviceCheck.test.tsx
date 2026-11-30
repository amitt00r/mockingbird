import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { USB_CAMERA, USB_MIC, installFakeAudioContext, installFakeMedia, BUILT_IN_CAMERA, type FakeStream } from '../test/fakeMedia';
import { renderWithMantine } from '../test/render';
import DeviceCheck from './DeviceCheck';
import { CandidateTile } from './Tiles';
import { useCamera } from './useCamera';

/** What the interview lobby puts together: the candidate's camera tile above the device check. */
function Lobby() {
  const camera = useCamera(true);
  return (
    <>
      <CandidateTile name="Test Candidate" stream={camera.stream} cameraError={camera.error} listening={false} />
      <DeviceCheck enabled cameraNotice={camera.notice} />
    </>
  );
}

/** The device the preview <video> is playing. */
function previewDevice(container: HTMLElement) {
  const video = container.querySelector('video') as (HTMLVideoElement & { srcObject: FakeStream | null }) | null;
  return video?.srcObject?.device.deviceId;
}

async function choose(label: 'Camera' | 'Microphone', option: string) {
  await userEvent.click(screen.getByLabelText(label, { selector: 'input' }));
  await userEvent.click(await screen.findByRole('option', { name: option }));
}

describe('lobby device check', () => {
  it('lists the cameras and microphones', async () => {
    installFakeMedia();
    installFakeAudioContext();
    renderWithMantine(<Lobby />);
    await userEvent.click(screen.getByLabelText('Camera', { selector: 'input' }));
    const cameras = await screen.findByRole('listbox');
    expect(within(cameras).getAllByRole('option').map((o) => o.textContent))
      .toEqual(['System default', 'Built-in Camera', 'USB Webcam']);
  });

  it('changes the preview when another camera is chosen, and remembers it', async () => {
    const media = installFakeMedia();
    installFakeAudioContext();
    const { container, unmount } = renderWithMantine(<Lobby />);
    await waitFor(() => expect(previewDevice(container)).toBe(BUILT_IN_CAMERA.deviceId));

    await choose('Camera', 'USB Webcam');

    await waitFor(() => expect(previewDevice(container)).toBe(USB_CAMERA.deviceId));
    expect(media.live('video').map((s) => s.device.deviceId)).toEqual([USB_CAMERA.deviceId]);
    expect(localStorage.getItem('device:camera')).toBe(USB_CAMERA.deviceId);

    // Next time the lobby opens, the USB camera is shown and selected straight away.
    unmount();
    const again = renderWithMantine(<Lobby />);
    await waitFor(() => expect(previewDevice(again.container)).toBe(USB_CAMERA.deviceId));
    await waitFor(() => expect(screen.getByLabelText('Camera', { selector: 'input' })).toHaveProperty('value', 'USB Webcam'));
  });

  it('goes back to the default camera when System default is chosen', async () => {
    installFakeMedia();
    installFakeAudioContext();
    localStorage.setItem('device:camera', USB_CAMERA.deviceId);
    const { container } = renderWithMantine(<Lobby />);
    await waitFor(() => expect(previewDevice(container)).toBe(USB_CAMERA.deviceId));
    await choose('Camera', 'System default');
    await waitFor(() => expect(previewDevice(container)).toBe(BUILT_IN_CAMERA.deviceId));
    expect(localStorage.getItem('device:camera')).toBeNull();
  });

  it('moves the microphone check to the chosen microphone, and remembers it', async () => {
    const media = installFakeMedia();
    installFakeAudioContext();
    renderWithMantine(<Lobby />);
    await choose('Microphone', 'USB Webcam Microphone');
    await waitFor(() => expect(media.live('audio').map((s) => s.device.deviceId)).toEqual([USB_MIC.deviceId]));
    expect(localStorage.getItem('device:microphone')).toBe(USB_MIC.deviceId);
  });

  it('says so when the chosen camera cannot be opened', async () => {
    installFakeMedia({ broken: [USB_CAMERA.deviceId] });
    installFakeAudioContext();
    const { container } = renderWithMantine(<Lobby />);
    await choose('Camera', 'USB Webcam');
    expect(await screen.findByText(/Couldn't open the chosen camera/)).toBeTruthy();
    expect(previewDevice(container)).toBe(BUILT_IN_CAMERA.deviceId);
  });

  it('shows the microphone level bar', async () => {
    installFakeMedia();
    const audio = installFakeAudioContext();
    renderWithMantine(<Lobby />);
    const bar = screen.getByRole('progressbar', { name: 'Microphone level' });
    audio.setLevel(0.1);
    await waitFor(() => expect(Number(bar.getAttribute('aria-valuenow'))).toBeGreaterThan(30));
  });
});
