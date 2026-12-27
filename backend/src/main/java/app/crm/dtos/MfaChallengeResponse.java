package app.crm.dtos;

public record MfaChallengeResponse(boolean mfaRequired, String mfaToken) {
}
