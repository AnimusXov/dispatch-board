import type { IncidentType, Priority } from '../../api/types';

export interface IncidentFormValues {
  type: IncidentType | '';
  priority: Priority | '';
  address: string;
  description: string;
}

export const ADDRESS_MIN = 3;
export const ADDRESS_MAX = 200;
export const DESCRIPTION_MAX = 2000;

/** Mirrors the server-side rules so most mistakes are caught before a round trip. */
export function validateIncidentForm(values: IncidentFormValues): Record<string, string> {
  const errors: Record<string, string> = {};
  if (!values.type) errors.type = 'Choose an incident type.';
  if (!values.priority) errors.priority = 'Choose a priority.';
  const address = values.address.trim();
  if (address.length < ADDRESS_MIN || address.length > ADDRESS_MAX) {
    errors.address = `Address must be ${ADDRESS_MIN}–${ADDRESS_MAX} characters.`;
  }
  if (values.description.length > DESCRIPTION_MAX) {
    errors.description = `Description must be at most ${DESCRIPTION_MAX} characters.`;
  }
  return errors;
}
