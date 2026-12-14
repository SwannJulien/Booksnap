import { KEY_STAGES } from '../user/account-options.js';

export function studentDetails({ keyStage, house }) {
  const keyStageLabel = KEY_STAGES.find(k => k.value === keyStage)?.label;
  return [keyStageLabel, house?.trim()].filter(Boolean).join(' · ');
}
