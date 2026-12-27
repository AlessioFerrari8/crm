export interface IOnboardingPayload {
  workspaceName: string;
  email: string;
  password: string;
  name: string;
  setupToken?: string;
}