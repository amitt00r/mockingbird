import { ActionIcon, Affix, Avatar, Badge, Button, CloseButton, FileButton, Group, Loader, Paper, ScrollArea, Stack, Text, Textarea, Tooltip, Transition } from '@mantine/core';
import { IconMessagePlus, IconMicrophone, IconMicrophoneOff, IconPaperclip, IconHeadset, IconHeadsetOff, IconSend, IconX } from '@tabler/icons-react';
import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { joinDictation } from '../dictation';
import { nikolaiAvatar } from '../avatar';
import { useCandidates } from '../candidates';
import { firstName, NIKOLAI, nikolaiGreeting, useNikolaiHidden, useNikolaiVoice } from '../nikolai';
import { cancelListening, checkSpeech, listen, ListenCancelled, speak, stopSpeaking, type Listener } from '../speech';
import { playDrawing } from '../nikolaiBoard';
import type { NikolaiBoardDrawing, NikolaiLink } from '../types';
import { DATA_CHANGED } from '../useAsync';
import { CHAT_PAUSE, usePref, useSpeechToText } from '../preferences';
import { useSilenceSubmit } from '../useSilenceSubmit';
import { loadScratch, outline } from '../whiteboard';
import { SilenceCountdown } from './SilenceCountdown';

interface ChatMessage {
  from: 'nikolai' | 'you';
  text: string;
  links?: NikolaiLink[];
  attachment?: string;
  error?: boolean;
}

/** An auto-opened mic with nothing said switches off after this long. */
const IDLE_MIC_MS = 30_000;

/** Where he draws (WhiteboardPage); its outline goes with each message while it is open. */
const WHITEBOARD = '/whiteboard';

const pause = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

/** How long a step stays when he isn't speaking it: about reading time, 1.5-5 s. */
const readingMs = (text: string) => Math.min(5000, 1500 + text.length * 25);

/** Tools that change data; after them, open pages reload. */
const WRITE_TOOLS = new Set(['add_company', 'add_interviewer', 'add_candidate', 'update_candidate_resume',
  'start_interview']);

/**
 * Nikolai: a floating button (bottom right) that opens a chat with the in-app assistant. Type or dictate (the mic
 * sends after 5 s of silence, on Enter, or when clicked off), attach a resume for starting interviews, and hear his
 * replies in his Russian-accented voice; when he finishes speaking, the mic opens for your answer. Starting an
 * interview opens its room. When he explains an architecture he draws it on the whiteboard page (opening it), step
 * by step as he says each part (nikolaiBoard.ts); while that page is open he gets its outline with each message.
 */
export function NikolaiWidget() {
  const hidden = useNikolaiHidden();
  const navigate = useNavigate();
  const location = useLocation();
  // His tools default to the candidate chosen in the header.
  const { active: activeCandidate, activeId: activeCandidateId } = useCandidates();
  const userName = firstName(activeCandidate?.name);
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>(() => [{ from: 'nikolai', text: nikolaiGreeting(userName) }]);
  const [conversationId, setConversationId] = useState<string | null>(null);
  const [input, setInput] = useState('');
  const [resume, setResume] = useState<File | null>(null);
  const [sending, setSending] = useState(false);
  const [voiceReady, setVoiceReady] = useState(false);
  const [micReady, setMicReady] = useState(false);
  // Hands-free (default on): he speaks his replies, the mic opens when he finishes, and silence sends.
  // Off: quiet text chat; the mic only listens when clicked.
  const [handsFree, setHandsFree] = useState(true);
  const voice = useNikolaiVoice();
  const [mic, setMic] = useState<'off' | 'starting' | 'on'>('off');
  const [partial, setPartial] = useState('');
  const greeted = useRef(false);
  // Bumped by New chat (and a candidate change), so a reply still on its way to the old conversation is dropped.
  const chatEpoch = useRef(0);
  // Until the chat starts, the opening line follows the candidate chosen in the header (they load after mount).
  useEffect(() => {
    if (greeted.current) return;
    setMessages((m) => (m.length === 1 ? [{ from: 'nikolai', text: nikolaiGreeting(userName) }] : m));
  }, [userName]);
  const listener = useRef<Listener | null>(null);
  const starting = useRef(false); // listen() still connecting
  const micFailed = useRef(false); // the last dictation broke off, so some of what was said may be missing
  const inputRef = useRef('');
  const viewport = useRef<HTMLDivElement>(null);

  // Hands-free dictation: after the chosen pause (Preferences, default 5 s) send what was said; nothing said,
  // nothing sent. The countdown shows for the last 3 s (or the last 60% of a short pause).
  const chatPauseMs = usePref(CHAT_PAUSE) * 1000;
  const chatSilence = useMemo(() => ({ submitMs: chatPauseMs, warningMs: Math.max(chatPauseMs - 3000, chatPauseMs * 0.4) }),
    [chatPauseMs]);
  const silence = useSilenceSubmit(mic === 'on' && !sending && handsFree, () => inputRef.current.trim().length > 0,
    () => { void stopMic(); }, chatSilence);

  // A mic opened with nothing said for 30 s switches itself off, so it never stays live unnoticed.
  const lastSpeechAt = useRef(0);
  useEffect(() => {
    if (mic !== 'on') return;
    lastSpeechAt.current = Date.now();
    const timer = setInterval(() => {
      if (!inputRef.current.trim() && Date.now() - lastSpeechAt.current > IDLE_MIC_MS) void stopMic(false);
    }, 1000);
    return () => clearInterval(timer);
  }, [mic]);

  // While dictating, Enter sends straight away, wherever the focus is (Shift+Enter still types a new line), and
  // in hands-free Esc calls off the auto-send until he hears more.
  const autoSending = mic === 'on' && !sending && handsFree;
  const cancelAutoSend = silence.cancel;
  useEffect(() => {
    if (mic !== 'on' || !open) return;
    const onKey = (e: globalThis.KeyboardEvent) => {
      if (e.isComposing || e.defaultPrevented) return;
      const isEnter = e.key === 'Enter' && !e.shiftKey;
      const isEsc = e.key === 'Escape' && autoSending;
      if (!isEnter && !isEsc) return;
      // Leave these keys alone in other fields on the page (e.g. a search box).
      const target = e.target as HTMLElement | null;
      const editable = target?.closest('input, textarea, select, [contenteditable="true"]');
      if (editable && !editable.closest('.nikolai-panel')) return;
      e.preventDefault();
      if (isEsc) cancelAutoSend();
      else void stopMic();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [mic, open, autoSending, cancelAutoSend]);

  const updateInput = (text: string) => {
    inputRef.current = text;
    setInput(text);
  };

  // Checked again when the dictation service is changed on the Preferences page, since he stays mounted.
  const speechToText = useSpeechToText();
  useEffect(() => {
    let stale = false;
    checkSpeech().then((s) => {
      if (stale) return;
      setVoiceReady(s.enabled);
      setMicReady(s.dictation.enabled);
    });
    return () => {
      stale = true;
    };
  }, [speechToText]);

  useEffect(() => {
    viewport.current?.scrollTo({ top: viewport.current.scrollHeight, behavior: 'smooth' });
  }, [messages, sending, partial, open]);

  // Leaving (closing the chat, or a page hiding him) stops his voice and the mic.
  useEffect(() => {
    if (open && !hidden) return;
    hush();
    void (listener.current ? listener.current.stop({ discard: true }) : starting.current && cancelListening());
    listener.current = null;
    setMic('off');
    setPartial('');
  }, [open, hidden]);

  // Latest values for callbacks that finish later (speech ending), and a counter that any interruption bumps.
  const live = useRef({ open, handsFree, sending });
  live.current = { open, handsFree, sending };
  const speechTurn = useRef(0);
  // Bumped by a new message or New chat, so a drawing still playing stops between steps.
  const drawTurn = useRef(0);
  // While he draws and narrates, nothing opens the mic by itself (it would hear him); a click on it still does.
  const drawing = useRef(false);

  /** Stops a drawing still playing (between steps), so the mic may open again. */
  const stopDrawing = () => {
    drawTurn.current++;
    drawing.current = false;
  };

  /** Stops his voice and cancels listening-after-speaking for whatever he was saying. */
  const hush = () => {
    speechTurn.current++;
    stopSpeaking();
  };

  /** Speaks, and when he has finished (not interrupted), opens the mic so the user can answer straight away. */
  const say = async (text: string) => {
    if (!voiceReady || !handsFree) return;
    const turn = ++speechTurn.current;
    try {
      await speak(text, voice);
    } catch {
      return; // voice unavailable right now; the chat still works as text
    }
    const { open: stillOpen, handsFree: stillOn, sending: busy } = live.current;
    if (turn === speechTurn.current && stillOpen && stillOn && !busy && !listener.current) void startMic();
  };

  const toggleOpen = () => {
    const next = !open;
    setOpen(next);
    if (!next) return;
    // The click that opens the chat is the user gesture that lets him speak and the mic start. First time: he
    // greets you and then listens (say() opens the mic); afterwards, with hands-free on, he listens straight away.
    if (!greeted.current) {
      greeted.current = true;
      void say(messages[0].text);
    } else if (handsFree && micReady && !sending) {
      void startMic();
    }
  };

  /**
   * Draws his diagrams on the whiteboard page one after another, saying each step (in hands-free mode, while the chat
   * is open; else each step stays for its reading time), then says his closing line, which opens the mic as any reply
   * does.
   */
  const drawAndSay = async (diagrams: NikolaiBoardDrawing[], closing: string) => {
    const turn = ++drawTurn.current;
    const cancelled = () => turn !== drawTurn.current;
    const voiceTurn = ++speechTurn.current;
    drawing.current = true;
    if (listener.current || starting.current) void stopMic(false);
    const narrate = async (text: string) => {
      const { open: stillOpen, handsFree: aloud } = live.current;
      if (voiceReady && aloud && stillOpen && voiceTurn === speechTurn.current) {
        try {
          await speak(text, voice);
          return;
        } catch {
          // voice unavailable: show the step for its reading time instead
        }
      }
      await pause(readingMs(text));
    };
    let drew = true;
    try {
      for (const diagram of diagrams) {
        if (cancelled() || !drew) break;
        drew = await playDrawing(diagram, narrate, cancelled);
      }
    } finally {
      if (!cancelled()) drawing.current = false; // a newer drawing keeps it set; a cancel clears it (stopDrawing)
    }
    if (cancelled()) return;
    if (!drew) {
      setMessages((m) => [...m, { from: 'nikolai', text: 'The whiteboard did not open, so I could not draw it.', error: true }]);
    }
    if (closing.trim()) void say(closing);
    else if (live.current.open && live.current.handsFree && !listener.current) void startMic();
  };

  const send = async (text = inputRef.current) => {
    const message = text.trim();
    if ((!message && !resume) || sending) return;
    hush();
    stopDrawing();
    const attachment = resume;
    setMessages((m) => [...m, { from: 'you', text: message || 'Here is my resume.', attachment: attachment?.name }]);
    updateInput('');
    setResume(null);
    setSending(true);
    const epoch = chatEpoch.current;
    try {
      const viewing = /^\/interviews\/(\d+)/.exec(location.pathname);
      const onBoard = location.pathname === WHITEBOARD;
      const scratch = onBoard ? loadScratch() : null;
      const reply = await api.nikolai.chat(conversationId, message || 'Here is my resume.', attachment,
        viewing ? Number(viewing[1]) : null, activeCandidateId, onBoard ? (scratch ? outline(scratch) : '') : null);
      if (epoch !== chatEpoch.current) {
        api.nikolai.forget(reply.conversationId).catch(() => { /* it expires on its own */ });
        return;
      }
      setConversationId(reply.conversationId);
      // A drawing's narration is part of what he said, before his closing line.
      const drawings = reply.drawings ?? [];
      const narration = drawings.flatMap((d) => d.steps.map((s) => s.say)).join(' ');
      setMessages((m) => [...m, { from: 'nikolai', text: [narration, reply.reply].filter(Boolean).join(' '), links: reply.links }]);
      if (reply.toolsUsed.some((t) => WRITE_TOOLS.has(t))) window.dispatchEvent(new Event(DATA_CHANGED));
      if (drawings.length) {
        if (location.pathname !== WHITEBOARD) navigate(WHITEBOARD);
        void drawAndSay(drawings, reply.reply);
      } else if (reply.navigateTo) {
        navigate(reply.navigateTo);
        // The interview room, or a reference page's practice popup, takes over: his mic must not hear the answers.
        if (/^\/interviews\/|#practice$/.test(reply.navigateTo)) setOpen(false);
        else void say(reply.reply);
      } else {
        void say(reply.reply);
      }
    } catch (err) {
      if (epoch !== chatEpoch.current) return;
      setMessages((m) => [...m, { from: 'nikolai', text: (err as Error).message, error: true }]);
      if (attachment) setResume(attachment); // let them retry with it
    } finally {
      setSending(false);
    }
  };

  /** Opens the mic; `byUser` (the mic button) also while he is drawing, and then his narration goes quiet. */
  const startMic = async (byUser = false) => {
    if (listener.current || starting.current || !micReady) return;
    if (drawing.current) {
      if (!byUser) return;
      speechTurn.current++; // the remaining steps show for their reading time instead of being spoken
    }
    stopSpeaking();
    setMic('starting');
    starting.current = true;
    micFailed.current = false;
    try {
      listener.current = await listen({
        onPartial: (t) => {
          setPartial(t);
          if (t) {
            silence.heard();
            lastSpeechAt.current = Date.now();
          }
        },
        onFinal: (t) => {
          silence.heard();
          lastSpeechAt.current = Date.now();
          updateInput(joinDictation(inputRef.current, t));
        },
        onError: (msg) => {
          micFailed.current = true;
          setMessages((m) => [...m, { from: 'nikolai', text: `Microphone: ${msg}`, error: true }]);
          void stopMic(false);
        },
      }, { candidateId: activeCandidateId });
      setMic('on');
    } catch (e) {
      setMic('off');
      if (!(e instanceof ListenCancelled)) {
        setMessages((m) => [...m, { from: 'nikolai', text: `Microphone: ${(e as Error).message}`, error: true }]);
      }
    } finally {
      starting.current = false;
    }
  };

  /** Stops dictation and, by default, sends what was said. */
  const stopMic = async (andSend = true) => {
    const l = listener.current;
    listener.current = null;
    setMic('off');
    if (l) await l.stop({ discard: !andSend });
    else if (starting.current) await cancelListening(); // still connecting: don't let it open afterwards
    setPartial('');
    if (andSend && !micFailed.current && inputRef.current.trim()) void send();
  };

  /** Turning hands-free off silences him and closes an open mic (without sending); on, it starts listening. */
  const toggleHandsFree = () => {
    if (handsFree) {
      hush();
      void stopMic(false);
    } else if (!sending) {
      void startMic();
    }
    setHandsFree(!handsFree);
  };

  /**
   * Clears the chat back to the greeting and starts a fresh session (the server forgets the old one). With the
   * chat closed he stays quiet and greets when it is next opened.
   */
  const newChat = () => {
    chatEpoch.current++;
    stopDrawing();
    hush();
    void stopMic(false);
    if (conversationId) api.nikolai.forget(conversationId).catch(() => { /* it expires on its own */ });
    setConversationId(null);
    const greeting = nikolaiGreeting(userName);
    setMessages([{ from: 'nikolai', text: greeting }]);
    if (open) void say(greeting);
    else greeted.current = false;
    updateInput('');
    setResume(null);
  };

  // Switching candidate in the header starts a fresh session for them, greeting them by name. A chat never opened
  // needs nothing: its greeting already follows the candidate.
  const shownCandidate = useRef(activeCandidateId);
  useEffect(() => {
    if (shownCandidate.current === activeCandidateId) return;
    shownCandidate.current = activeCandidateId;
    if (greeted.current || conversationId) newChat();
  }, [activeCandidateId]); // eslint-disable-line react-hooks/exhaustive-deps

  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      // Dictating: stop the mic and send what was said; otherwise just send.
      void (mic === 'on' ? stopMic() : send());
    }
  };

  if (hidden) return null;

  return (
    <>
      <Transition mounted={open} transition="pop-bottom-right" duration={180}>
        {(style) => (
          <Paper style={style} className="nikolai-panel" shadow="xl" withBorder>
            <Group justify="space-between" p="sm" className="nikolai-head" wrap="nowrap">
              <Group gap="sm" wrap="nowrap">
                <Avatar src={nikolaiAvatar} size={40} radius="xl" />
                <div>
                  <Text fw={700} lh={1.2}>{NIKOLAI.name}</Text>
                  <Text size="xs" c="dimmed">Your interview coach</Text>
                </div>
              </Group>
              <Group gap={4} wrap="nowrap">
                <Tooltip label="New chat: clear this conversation and start fresh">
                  <ActionIcon variant="subtle" color="gray" size="lg" aria-label="New chat" onClick={newChat}
                    disabled={sending || messages.length <= 1}>
                    <IconMessagePlus size={18} />
                  </ActionIcon>
                </Tooltip>
                {(voiceReady || micReady) && (
                  <Tooltip multiline w={240} label={handsFree
                    ? 'Hands-free is on: Nikolai speaks, then listens; a 5 s pause sends. Click for a quiet text chat.'
                    : 'Hands-free is off: Nikolai stays quiet and the mic only listens when you click it.'}>
                    <ActionIcon size="lg" variant={handsFree ? 'filled' : 'subtle'}
                      color={handsFree ? undefined : 'gray'} onClick={toggleHandsFree} aria-pressed={handsFree}
                      aria-label={handsFree ? 'Hands-free on' : 'Hands-free off'}>
                      {handsFree ? <IconHeadset size={18} /> : <IconHeadsetOff size={18} />}
                    </ActionIcon>
                  </Tooltip>
                )}
                <CloseButton onClick={() => setOpen(false)} aria-label="Close chat" />
              </Group>
            </Group>

            <ScrollArea className="nikolai-log" viewportRef={viewport} px="sm">
              <Stack gap="sm" py="sm">
                {messages.map((m, i) => (
                  <div key={i} className={`nikolai-msg ${m.from}`}>
                    <div className={`nikolai-bubble ${m.from} ${m.error ? 'error' : ''}`}>
                      {m.attachment && <Badge size="xs" variant="white" mb={4} leftSection={<IconPaperclip size={10} />}>{m.attachment}</Badge>}
                      <Text size="sm" className="pre-wrap">{m.text}</Text>
                    </div>
                    {m.links && m.links.length > 0 && (
                      <Group gap={6} mt={6}>
                        {m.links.map((l) => (
                          <Button key={l.to} component={Link} to={l.to} size="compact-xs" variant="light"
                            onClick={() => setOpen(false)}>
                            {l.label}
                          </Button>
                        ))}
                      </Group>
                    )}
                  </div>
                ))}
                {sending && (
                  <Group gap="xs" className="nikolai-msg nikolai">
                    <div className="nikolai-bubble nikolai"><Loader size="xs" type="dots" /></div>
                  </Group>
                )}
              </Stack>
            </ScrollArea>

            <Stack gap={6} p="sm" className="nikolai-composer">
              <SilenceCountdown remainingMs={silence.remainingMs} action="Sending" timing={chatSilence}
                hint="Enter sends now · Esc cancels" />
              {silence.cancelled && autoSending && (
                <Text size="xs" c="dimmed">Auto-send cancelled. Keep talking to turn it back on, or press
                  Enter to send.</Text>
              )}
              {partial && <Text size="xs" c="dimmed" fs="italic">{partial}…</Text>}
              {resume && (
                <Group gap={4}>
                  <Badge variant="light" leftSection={<IconPaperclip size={12} />}
                    rightSection={<IconX size={12} className="clickable" onClick={() => setResume(null)} />}>
                    {resume.name}
                  </Badge>
                </Group>
              )}
              <Group gap={6} align="flex-end" wrap="nowrap">
                <FileButton onChange={setResume} accept=".pdf,.txt,.md,application/pdf,text/plain">
                  {(props) => (
                    <Tooltip label="Attach a resume for starting interviews">
                      <ActionIcon {...props} variant="subtle" color="gray" size="lg" aria-label="Attach resume">
                        <IconPaperclip size={18} />
                      </ActionIcon>
                    </Tooltip>
                  )}
                </FileButton>
                <Textarea style={{ flex: 1 }} autosize minRows={1} maxRows={5} value={input}
                  onChange={(e) => { speechTurn.current++; updateInput(e.currentTarget.value); }} onKeyDown={onKeyDown}
                  placeholder={mic === 'on' ? (handsFree ? 'Listening… pause or press Enter to send' : 'Listening… press Enter to send') : 'Type or speak to Nikolai…'} />
                {micReady && (
                  <Tooltip label={mic === 'on' ? 'Stop and send (Enter)' : 'Speak'}>
                    <ActionIcon size="lg" variant={mic === 'on' ? 'filled' : 'light'}
                      color={mic === 'on' ? 'red' : undefined} loading={mic === 'starting'} disabled={sending}
                      onClick={() => (mic === 'on' ? stopMic() : startMic(true))} aria-label="Speak to Nikolai">
                      {mic === 'on' ? <IconMicrophone size={18} /> : <IconMicrophoneOff size={18} />}
                    </ActionIcon>
                  </Tooltip>
                )}
                <ActionIcon size="lg" onClick={() => send()} loading={sending}
                  disabled={!input.trim() && !resume} aria-label="Send">
                  <IconSend size={18} />
                </ActionIcon>
              </Group>
            </Stack>
          </Paper>
        )}
      </Transition>

      <Affix position={{ bottom: 24, right: 24 }} zIndex={200}>
        <Tooltip label={open ? 'Close chat' : 'Talk to Nikolai'} position="left">
          <button type="button" className={`nikolai-fab ${open ? 'open' : ''}`} onClick={toggleOpen}
            aria-label={open ? 'Close chat with Nikolai' : 'Talk to Nikolai'}>
            <img src={nikolaiAvatar} alt="" />
          </button>
        </Tooltip>
      </Affix>
    </>
  );
}
