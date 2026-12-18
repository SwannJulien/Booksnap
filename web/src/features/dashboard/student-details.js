import { KEY_STAGES } from '../user/account-options.js';

export function keyStageLabel(keyStage) {
  return KEY_STAGES.find(k => k.value === keyStage)?.label ?? '';
}

export function studentDetails({ keyStage, house }) {
  return [keyStageLabel(keyStage), house?.trim()].filter(Boolean).join(' · ');
}
