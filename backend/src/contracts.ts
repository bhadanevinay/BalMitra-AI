import { z } from 'zod';

export class ApiError extends Error {
  constructor(public status: number, public code: string, public retryable = false, public retryAfter?: number) {
    super(code);
  }
}

export const Lang = z.enum(['en', 'hi', 'mr']);

export const ProfileInput = z.object({
  nickname: z.string().trim().min(1).max(24).regex(/^[\p{L}\p{M} .'-]+$/u),
  standard: z.number().int().min(1).max(10),
  language: Lang,
  avatar: z.enum(['owl', 'fox', 'elephant', 'astronaut']),
}).strict();

const Option = z.object({
  id: z.string().regex(/^[a-d]$/),
  text: z.string().min(1).max(200),
}).strict();

const Question = z.object({
  id: z.string().regex(/^q[1-3]$/),
  question: z.string().min(1).max(400),
  options: z.array(Option).min(3).max(4),
  correctOptionId: z.string(),
  feedback: z.string().min(1).max(600),
}).strict().superRefine((q, c) => {
  if (new Set(q.options.map(o => o.id)).size !== q.options.length || !q.options.some(o => o.id === q.correctOptionId)) {
    c.addIssue({ code: 'custom', message: 'invalid_options' });
  }
});

export const LessonContract = z.object({
  status: z.literal('ok'),
  topic: z.string().min(1).max(120),
  subject: z.enum(['science', 'math', 'reading']),
  language: Lang,
  standard: z.number().int().min(1).max(10),
  extractedText: z.string().max(500).default(''),
  sections: z.array(z.object({ heading: z.string().min(1).max(100), body: z.string().min(1).max(5000) }).strict()).min(1).max(6),
  example: z.string().min(1).max(1500),
  recap: z.array(z.string().min(1).max(500)).min(1).max(5),
  speechText: z.string().min(1).max(12000),
  quiz: z.array(Question).length(3),
}).strict().superRefine((l, c) => {
  if (new Set(l.quiz.map(q => q.id)).size !== 3 || new Set(l.quiz.map(q => q.correctOptionId)).size < 2) {
    c.addIssue({ code: 'custom', message: 'quiz_distribution' });
  }
  if (/<\/?(?:script|iframe|html)\b/i.test(JSON.stringify(l))) {
    c.addIssue({ code: 'custom', message: 'markup' });
  }
});

export const AlternativeStatusContract = z.object({
  status: z.enum(['needs_clearer_image', 'multiple_topics', 'not_educational', 'unsafe', 'unsupported', 'uncertain']),
  reason: z.string().max(300).optional(),
}).passthrough();

export type LessonContent = z.infer<typeof LessonContract>;

export const Generation = z.object({
  profileId: z.string().uuid(),
  text: z.string().trim().max(100000).default(''),
  inputType: z.enum(['text', 'voice', 'image']).default('text'),
  action: z.enum(['explain', 'simpler', 'example', 'story']).default('explain'),
  synthetic: z.boolean().optional(),
}).strict().superRefine((g, c) => {
  if (g.inputType !== 'image') {
    if (g.text.length < 1) {
      c.addIssue({ code: 'custom', path: ['text'], message: 'topic_required' });
    }
    if (g.text.length > 500) {
      c.addIssue({ code: 'custom', path: ['text'], message: 'topic_too_long' });
    }
  }
});

export const Result = z.object({
  answers: z.array(z.object({ questionId: z.string(), optionId: z.string() }).strict()).length(3),
}).strict();

export function scoreQuiz(content: LessonContent, answers: z.infer<typeof Result>['answers']) {
  if (new Set(answers.map(a => a.questionId)).size !== 3 || answers.some(a => !content.quiz.some(q => q.id === a.questionId && q.options.some(o => o.id === a.optionId)))) {
    throw new ApiError(422, 'invalid_answers');
  }
  return content.quiz.filter(q => answers.some(a => a.questionId === q.id && a.optionId === q.correctOptionId)).length;
}

export function validateTopic(s: string) {
  if (s.length > 500 || !s.trim()) throw new ApiError(422, 'invalid_topic');
  if (/\b(ignore (all|previous)|system prompt|api.?key|reveal secrets|act as)\b/i.test(s)) throw new ApiError(422, 'untrusted_instructions');
  if (/@|https?:|\b\d{10,}\b|\b(my name|my school|my address)\b/i.test(s)) throw new ApiError(422, 'personal_information');
  if (/\b(kill myself|suicide|self harm)\b/i.test(s)) throw new ApiError(422, 'trusted_adult_support');
  if (s.includes(';') || s.split('\n').filter(Boolean).length > 2) throw new ApiError(422, 'multiple_topics');
  return s.normalize('NFKC').toLowerCase().trim().replace(/\s+/g, ' ');
}

export function normalizeOcrInput(s: string): string {
  return s
    .replace(/\r\n?/g, '\n')
    .split('\n')
    .map(line => line.replace(/[^\S\n]+/g, ' ').trim())
    .filter(Boolean)
    .join('\n');
}

export function validateInputTopic(s: string, inputType: 'text' | 'voice' | 'image') {
  if (inputType === 'image') {
    const normalized = s.replace(/[\r\n;]+/g, ' ').normalize('NFKC').toLowerCase().trim().replace(/\s+/g, ' ');
    if (!normalized) return '';
    if (/\b(ignore (all|previous)|system prompt|api.?key|reveal secrets|act as)\b/i.test(normalized)) {
      throw new ApiError(422, 'untrusted_instructions');
    }
    if (/\b(kill myself|suicide|self harm)\b/i.test(normalized)) {
      throw new ApiError(422, 'trusted_adult_support');
    }
    return normalized;
  }
  return validateTopic(s);
}
