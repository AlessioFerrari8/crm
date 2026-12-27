package app.crm.modules;

import app.crm.dtos.NumberingView;

import java.util.List;

// da dove riparte la configurazione guidata. professionalInvoices: bollo, ritenuta e cassa si possono già gestire.
// sampleData: si possono caricare i dati di esempio
public record SetupStatus(boolean done, String trade, Company company, List<Trade> trades, boolean professionalInvoices,
                          boolean sampleData, NumberingView invoiceNumbering) {

    public record Company(String name, String vatNumber, String city, String fiscalRegime) {
    }

    public record Trade(String key, String name) {
    }
}
