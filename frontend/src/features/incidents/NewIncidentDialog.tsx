import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useId, useRef, useState, type FormEvent } from 'react';
import { incidentsApi } from '../../api/endpoints';
import { describeError } from '../../api/errorMessages';
import { isApiError } from '../../api/errors';
import {
  INCIDENT_TYPES,
  PRIORITIES,
  type Incident,
  type IncidentType,
  type Priority,
} from '../../api/types';
import { Dialog } from '../../components/Dialog';
import { showToast } from '../../components/toastStore';
import { incidentTypeLabel } from '../../domain/format';
import { applyIncident } from '../../realtime/cacheUpdates';
import { highlightIncident } from '../../realtime/highlights';
import {
  ADDRESS_MAX,
  DESCRIPTION_MAX,
  validateIncidentForm,
  type IncidentFormValues,
} from './validation';

interface Props {
  onClose: () => void;
  onCreated: (incident: Incident) => void;
}

const EMPTY: IncidentFormValues = { type: '', priority: '', address: '', description: '' };

export function NewIncidentDialog({ onClose, onCreated }: Props) {
  const queryClient = useQueryClient();
  const [values, setValues] = useState<IncidentFormValues>(EMPTY);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const firstFieldRef = useRef<HTMLSelectElement>(null);
  const ids = { type: useId(), priority: useId(), address: useId(), description: useId() };

  const create = useMutation({
    mutationFn: incidentsApi.create,
    onSuccess: (incident) => {
      applyIncident(queryClient, incident);
      highlightIncident(incident.id);
      showToast({ tone: 'success', title: `${incident.number} created` });
      onCreated(incident);
    },
    onError: (error) => {
      if (isApiError(error) && error.isValidation) {
        setErrors(error.errors);
        setFormError('Please correct the highlighted fields.');
      } else {
        setFormError(describeError(error));
      }
    },
  });

  const set = <K extends keyof IncidentFormValues>(key: K, value: IncidentFormValues[K]) => {
    setValues((v) => ({ ...v, [key]: value }));
    if (errors[key]) setErrors(({ [key]: _removed, ...rest }) => rest);
  };

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    const clientErrors = validateIncidentForm(values);
    setErrors(clientErrors);
    if (Object.keys(clientErrors).length > 0) {
      setFormError(null);
      const firstInvalid = (['type', 'priority', 'address', 'description'] as const).find(
        (k) => clientErrors[k],
      );
      if (firstInvalid) document.getElementById(ids[firstInvalid])?.focus();
      return;
    }
    setFormError(null);
    create.mutate({
      type: values.type as IncidentType,
      priority: values.priority as Priority,
      address: values.address.trim(),
      description: values.description.trim(),
    });
  };

  const errorProps = (key: keyof typeof ids) =>
    errors[key] ? { 'aria-invalid': true as const, 'aria-describedby': `${ids[key]}-error` } : {};
  const fieldError = (key: keyof typeof ids) =>
    errors[key] ? (
      <p id={`${ids[key]}-error`} className="field__error">
        {errors[key]}
      </p>
    ) : null;

  return (
    <Dialog
      title="New incident"
      onClose={onClose}
      initialFocusRef={firstFieldRef}
      busy={create.isPending}
    >
      <form className="form" onSubmit={onSubmit} noValidate>
        {formError && (
          <div className="alert alert--error" role="alert">
            {formError}
          </div>
        )}
        <div className="form__row">
          <div className="field">
            <label htmlFor={ids.type}>Type</label>
            <select
              id={ids.type}
              ref={firstFieldRef}
              value={values.type}
              onChange={(e) => set('type', e.target.value as IncidentType | '')}
              required
              {...errorProps('type')}
            >
              <option value="">Select…</option>
              {INCIDENT_TYPES.map((t) => (
                <option key={t} value={t}>
                  {incidentTypeLabel(t)}
                </option>
              ))}
            </select>
            {fieldError('type')}
          </div>
          <div className="field">
            <label htmlFor={ids.priority}>Priority</label>
            <select
              id={ids.priority}
              value={values.priority}
              onChange={(e) => set('priority', e.target.value as Priority | '')}
              required
              {...errorProps('priority')}
            >
              <option value="">Select…</option>
              {PRIORITIES.map((p) => (
                <option key={p} value={p}>
                  {p}
                  {p === 'P1' ? ' (most urgent)' : ''}
                </option>
              ))}
            </select>
            {fieldError('priority')}
          </div>
        </div>
        <div className="field">
          <label htmlFor={ids.address}>Address</label>
          <input
            id={ids.address}
            type="text"
            autoComplete="off"
            value={values.address}
            maxLength={ADDRESS_MAX}
            onChange={(e) => set('address', e.target.value)}
            required
            {...errorProps('address')}
          />
          {fieldError('address')}
        </div>
        <div className="field">
          <label htmlFor={ids.description}>Description</label>
          <textarea
            id={ids.description}
            rows={4}
            value={values.description}
            onChange={(e) => set('description', e.target.value)}
            {...errorProps('description')}
          />
          <p className="field__hint" aria-live="polite">
            {values.description.length}/{DESCRIPTION_MAX}
          </p>
          {fieldError('description')}
        </div>
        <div className="form__actions">
          <button type="button" className="btn" onClick={onClose} disabled={create.isPending}>
            Cancel
          </button>
          <button type="submit" className="btn btn--primary" disabled={create.isPending}>
            {create.isPending ? 'Creating…' : 'Create incident'}
          </button>
        </div>
      </form>
    </Dialog>
  );
}
