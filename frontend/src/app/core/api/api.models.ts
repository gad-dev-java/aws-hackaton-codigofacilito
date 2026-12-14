export type FieldId =
  | 'nombreCompleto' | 'domicilio' | 'distrito' | 'taller' | 'turno' | 'apoyoPreferido';
export const FIELD_IDS: readonly FieldId[] = [
  'nombreCompleto', 'domicilio', 'distrito', 'taller', 'turno', 'apoyoPreferido',
];
export interface FormField {
  id: FieldId; order: number; label: string; question: string; required: boolean;
  kind: 'TEXT' | 'SINGLE_CHOICE'; example: string;
  instruction: { id: string; text: string; pageNumber: 1 };
  options: { value: string; label: string }[];
  textValidation: {
    minGraphemes: number; maxGraphemes: number;
    characterSet: 'PERSON_NAME' | 'POSTAL_ADDRESS'; normalization: 'NFC_TRIM_COLLAPSE_SPACES';
  } | null;
}
export interface FormDefinition {
  templateId: 'taller-demo'; templateVersion: 'v1'; title: string; language: 'es';
  pageCount: 1; demoNotice: string; fields: FormField[];
}
export interface GuideItem {
  fieldId: FieldId; explanation: string;
  source: { instructionId: string; text: string; pageNumber: 1; documentId: string | null };
}
export interface ConfirmedAnswer {
  fieldId: FieldId; value: string | null; displayValue: string; confirmed: true;
  revision: number; updatedAt: string;
}
export interface ExportResource {
  exportId: string; revision: number; downloadPath: string; mediaType: 'application/pdf';
  fileName: 'inscripcion-taller-demo-v1.pdf'; createdAt: string; expiresAt: string;
}
export interface SessionSnapshot {
  sessionId: string; status: 'PREPARING' | 'ACTIVE' | 'COMPLETED'; revision: number;
  createdAt: string; updatedAt: string; expiresAt: string; form: FormDefinition;
  source: { mode: 'EXAMPLE' | 'UPLOAD'; document: InputDocument | null };
  guide: { status: 'WAITING' | 'READY' | 'FAILED'; origin: 'PREPARED' | 'GENERATED' | null; documentId: string | null; items: GuideItem[] };
  answers: Record<FieldId, ConfirmedAnswer | null>;
  progress: {
    currentStep: 'PREPARATION' | 'FORM' | 'REVIEW' | 'RESULT'; currentFieldId: FieldId | null;
    confirmedCount: number; requiredConfirmedCount: number; totalFields: 6;
    requiredFields: 5; canExport: boolean;
  };
  export: { status: 'READY' | 'OUTDATED'; resource: ExportResource } | null;
  pollAfterSeconds: number | null;
}
export interface SessionCreated { session: SessionSnapshot; accessToken: string; tokenType: 'Bearer' }
export interface SaveAnswerRequest { value: string | null; confirmed: true; expectedRevision: number }
export interface FieldError { fieldId: FieldId | null; pointer: string; code: string; message: string }
export interface BackendProblem {
  status: number; code: string; detail: string; retryable: boolean; requestId?: string;
  currentRevision?: number; errors?: FieldError[]; limitScope?: 'REQUEST_RATE' | 'SESSION' | 'DEMO';
}

export type DocumentStatus = 'AWAITING_UPLOAD' | 'QUEUED' | 'ANALYZING' | 'PREPARING_GUIDE' | 'READY' | 'REJECTED' | 'FAILED';
export type DocumentAction = 'CHOOSE_FILE' | 'RETRY_ANALYSIS' | 'USE_EXAMPLE';
export type DocumentProblemCode = 'EMPTY_FILE' | 'FILE_SIZE_MISMATCH' | 'FILE_TOO_LARGE' | 'UNSUPPORTED_FILE_TYPE'
  | 'ENCRYPTED_PDF' | 'MULTIPLE_PAGES' | 'UNRECOGNIZED_FORM' | 'UNREADABLE_DOCUMENT' | 'INCONSISTENT_FORM'
  | 'ANALYSIS_FAILED' | 'ANALYSIS_DISPATCH_FAILED';
export interface DocumentProblem {
  code: DocumentProblemCode; message: string; retryable: boolean; actions: DocumentAction[];
}
export interface InputDocument {
  documentId: string; status: DocumentStatus; fileName: string;
  contentType: 'application/pdf' | 'image/jpeg' | 'image/png'; fileSizeBytes: number;
  pageCount: number | null; createdAt: string; updatedAt: string; problem: DocumentProblem | null;
}
export interface UploadRequest {
  fileName: string; contentType: InputDocument['contentType']; fileSizeBytes: number;
  expectedDocumentId: string | null;
}
export interface RetryAnalysisRequest { expectedDocumentId: string }
export interface UseExampleRequest { expectedDocumentId: string | null }
export interface UploadAuthorized {
  documentId: string; session: SessionSnapshot;
  upload: { method: 'POST'; url: string; fields: Record<string,string>; expiresAt: string;
    fileSizeBytes: number; maxFileSizeBytes: 5242880; successStatus: 204 };
}
