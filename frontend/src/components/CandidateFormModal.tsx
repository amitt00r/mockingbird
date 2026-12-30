import { Alert, Button, FileInput, Group, Modal, Stack, Text, TextInput } from '@mantine/core';
import { IconFileText } from '@tabler/icons-react';
import { useEffect, useState, type FormEvent } from 'react';
import { api, ApiError } from '../api';
import { candidatesChanged } from '../candidates';
import type { Candidate } from '../types';
import VoiceEnrolment, { SENTENCES } from './VoiceEnrolment';

const MAX_RESUME_BYTES = 10 * 1024 * 1024;
const MAX_NAME = 100;

type Errors = Partial<Record<'name' | 'resume' | 'voice', string>>;

/**
 * Enrols a candidate (name + resume) or, given `candidate`, renames them and/or replaces their resume. The AI reads a
 * new resume into text once, here, which takes a few seconds; interviews then use that text. Either can also add a
 * voice profile, which is optional (`VoiceEnrolment`): the sentences are sent once the candidate is saved.
 */
export default function CandidateFormModal({ opened, candidate, onClose, onSaved }: {
  opened: boolean;
  /** The candidate being edited; null to add one. */
  candidate: Candidate | null;
  onClose: () => void;
  onSaved?: (saved: Candidate) => void;
}) {
  const [name, setName] = useState('');
  const [resume, setResume] = useState<File | null>(null);
  const [errors, setErrors] = useState<Errors>({});
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  /** The sentences read for a voice profile, by position; null = not adding one. */
  const [recordings, setRecordings] = useState<(ArrayBuffer | null)[] | null>(null);
  const [removeVoice, setRemoveVoice] = useState(false);
  /** Saved, but their voice wasn't: the form stays open to try again, now editing them. */
  const [created, setCreated] = useState<Candidate | null>(null);
  const existing = candidate ?? created;

  useEffect(() => {
    if (!opened) return;
    setName(candidate?.name ?? '');
    setResume(null);
    setErrors({});
    setError(null);
    setRecordings(null);
    setRemoveVoice(false);
    setCreated(null);
  }, [opened, candidate]);

  const check = (): Errors => {
    const found: Errors = {};
    if (!name.trim()) found.name = "Enter the candidate's name.";
    else if (name.trim().length > MAX_NAME) found.name = `Name must be ${MAX_NAME} characters or fewer.`;
    if (!resume && !existing) found.resume = 'Upload the resume.';
    else if (resume && resume.size > MAX_RESUME_BYTES) found.resume = 'Resume must be 10 MB or smaller.';
    else if (resume && !/\.(pdf|txt|md)$/i.test(resume.name)) found.resume = 'Resume must be a PDF or a .txt/.md file.';
    if (recordings?.some((r) => !r)) found.voice = `Read all ${SENTENCES.length} sentences, or turn the voice profile off.`;
    return found;
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const found = check();
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0) return;
    setSaving(true);
    try {
      const saved = existing
        ? await api.candidates.update(existing.id, name.trim() === existing.name ? null : name.trim(), resume)
        : await api.candidates.create(name.trim(), resume as File);
      if (!candidate && !created) {
        setCreated(saved);
        setResume(null);
        onSaved?.(saved);
      }
      try {
        if (recordings) await api.candidates.enrolVoice(saved.id, recordings as ArrayBuffer[]);
        else if (removeVoice) await api.candidates.removeVoice(saved.id);
      } finally {
        candidatesChanged();
      }
      if (candidate) onSaved?.(saved);
      onClose();
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.errors).length > 0) setErrors(err.errors as Errors);
      else setError((err as Error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal opened={opened} onClose={onClose} closeOnClickOutside={!saving} closeOnEscape={!saving}
      withCloseButton={!saving} title={existing ? `Edit ${existing.name}` : 'Add a candidate'} centered>
      <form onSubmit={submit} noValidate>
        <Stack gap="md">
          <TextInput label="Name" required value={name} error={errors.name} maxLength={MAX_NAME} data-autofocus
            onChange={(e) => { setName(e.currentTarget.value); setErrors(({ name: _, ...rest }) => rest); }} />
          <FileInput label={existing ? 'Replace resume' : 'Resume'} required={!existing} clearable
            description={existing
              ? `Now: ${existing.resumeFileName ?? 'resume'}. Past interviews keep the resume they were run with.`
              : 'PDF or .txt, up to 10 MB. It is read once, now; every interview uses that text.'}
            placeholder={existing ? 'Keep the current resume' : 'Choose a resume'}
            accept=".pdf,.txt,.md,application/pdf,text/plain" value={resume} error={errors.resume}
            leftSection={<IconFileText size={16} />}
            onChange={(f) => { setResume(f); setErrors(({ resume: _, ...rest }) => rest); }} />
          <VoiceEnrolment enrolled={!!existing?.voiceEnrolledAt} recordings={recordings} removing={removeVoice}
            disabled={saving} error={errors.voice}
            onRemoving={setRemoveVoice}
            onRecordings={(r) => { setRecordings(r); setErrors(({ voice: _, ...rest }) => rest); }} />
          {created && errors.voice && (
            <Alert color="yellow">{created.name} was added, but without a voice profile. Fix it here, or cancel to go without.</Alert>
          )}
          {error && <Alert color="red">{error}</Alert>}
          <Group justify="flex-end" gap="sm">
            {saving && resume && <Text size="sm" c="dimmed">Reading the resume…</Text>}
            <Button variant="default" onClick={onClose} disabled={saving}>Cancel</Button>
            <Button type="submit" loading={saving} loaderProps={{ type: 'dots' }}>
              {existing ? 'Save' : 'Add candidate'}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
