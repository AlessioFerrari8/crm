package app.crm.dtos;

public record MfaSetupResponse(String secretBase32, String qrPng) {
}
