package app.crm.services;

import app.crm.entities.EInvoice;
import org.springframework.stereotype.Component;

@Component
public class ManualSdiTransport implements SdiTransport {
    @Override public String name() { return "manual"; }
    @Override public boolean isConfigured() { return true; }
    @Override public SdiSendResult send(EInvoice invoice) { return new SdiSendResult(false, null); }
}
