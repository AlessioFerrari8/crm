import { phoneIt } from '../it/phone';

export const phoneEn: Record<keyof typeof phoneIt, string> = {
  'phone.actions': 'Actions',
  'phone.call': 'Call',
  'phone.whatsapp': 'WhatsApp',
  'phone.returnQuestion': 'How did it go with {name}?',
  'phone.returnQuestionGeneric': 'How did it go?',
  'phone.answered': 'Answered',
  'phone.noAnswer': 'No answer',
  'phone.callBack': 'Call back',
  'phone.note': 'Note',
  'phone.notePlaceholder': 'Add a note (optional)',
  'phone.ignore': 'Ignore',
  'phone.saved': 'Activity saved'
};
