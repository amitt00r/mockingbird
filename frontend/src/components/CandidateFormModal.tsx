import { Alert, Button, FileInput, Group, Modal, Stack, Text, TextInput } from '@mantine/core';
import { IconFileText } from '@tabler/icons-react';
import { useEffect, useState, type FormEvent } from 'react';
import { api, ApiError } from '../api';
import { candidatesChanged } from '../candidates';
import type { Candidate } from '../types';

const MAX_RESUME_BYTES = 10 * 1024 * 1024;
const MAX_NAME = 100;

type Errors = Partial<Record<'name' | 'resume', string>>;

/**
 * Enrols a candidate (name + resume) or, given `candidate`, renames them and/or replaces their resume. The AI reads a
 * new resume into text once, here, which takes a few seconds; interviews then use that text.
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

  useEffect(() => {
    if (!opened) return;
    setName(candidate?.name ?? '');
    setResume(null);
    setErrors({});
    setError(null);
  }, [opened, candidate]);

  const check = (): Errors => {
    const found: Errors = {};
    if (!name.trim()) found.name = "Enter the candidate's name.";
    else if (name.trim().length > MAX_NAME) found.name = `Name must be ${MAX_NAME} characters or fewer.`;
    if (!resume && !candidate) found.resume = 'Upload the resume.';
    else if (resume && resume.size > MAX_RESUME_BYTES) found.resume = 'Resume must be 10 MB or smaller.';
    else if (resume && !/\.(pdf|txt|md)$/i.test(resume.name)) found.resume = 'Resume must be a PDF or a .txt/.md file.';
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
      const saved = candidate
        ? await api.candidates.update(candidate.id, name.trim() === candidate.name ? null : name.trim(), resume)
        : await api.candidates.create(name.trim(), resume as File);
      candidatesChanged();
      onSaved?.(saved);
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
      withCloseButton={!saving} title={candidate ? `Edit ${candidate.name}` : 'Add a candidate'} centered>
      <form onSubmit={submit} noValidate>
        <Stack gap="md">
          <TextInput label="Name" required value={name} error={errors.name} maxLength={MAX_NAME} data-autofocus
            onChange={(e) => { setName(e.currentTarget.value); setErrors(({ name: _, ...rest }) => rest); }} />
          <FileInput label={candidate ? 'Replace resume' : 'Resume'} required={!candidate} clearable
            description={candidate
              ? `Now: ${candidate.resumeFileName ?? 'resume'}. Past interviews keep the resume they were run with.`
              : 'PDF or .txt, up to 10 MB. It is read once, now; every interview uses that text.'}
            placeholder={candidate ? 'Keep the current resume' : 'Choose a resume'}
            accept=".pdf,.txt,.md,application/pdf,text/plain" value={resume} error={errors.resume}
            leftSection={<IconFileText size={16} />}
            onChange={(f) => { setResume(f); setErrors(({ resume: _, ...rest }) => rest); }} />
          {error && <Alert color="red">{error}</Alert>}
          <Group justify="flex-end" gap="sm">
            {saving && resume && <Text size="sm" c="dimmed">Reading the resume…</Text>}
            <Button variant="default" onClick={onClose} disabled={saving}>Cancel</Button>
            <Button type="submit" loading={saving} loaderProps={{ type: 'dots' }}>
              {candidate ? 'Save' : 'Add candidate'}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
