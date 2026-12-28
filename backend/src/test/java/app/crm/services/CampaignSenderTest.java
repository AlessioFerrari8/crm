package app.crm.services;

import app.crm.config.StartupGate;
import app.crm.modules.ModuleService;
import app.crm.repositories.CampaignRecipientRepository;
import app.crm.repositories.CampaignRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CampaignSenderTest {

    @Mock private CampaignRepository campaigns;
    @Mock private CampaignRecipientRepository recipients;
    @Mock private CampaignDelivery delivery;
    @Mock private StartupGate startupGate;
    @Mock private OutboundGate outboundGate;
    @Mock private ModuleService modules;
    @InjectMocks private CampaignSender sender;

    @Test
    void withTheModuleOffNothingLeaves() {
        when(startupGate.isReady()).thenReturn(true);
        when(outboundGate.open()).thenReturn(true);
        when(modules.isEnabled("marketing")).thenReturn(false);

        sender.tick();

        verifyNoInteractions(campaigns, recipients, delivery);
    }

    @Test
    void withOutgoingCommunicationPausedNothingLeaves() {
        when(startupGate.isReady()).thenReturn(true);
        when(outboundGate.open()).thenReturn(false);

        sender.tick();

        verifyNoInteractions(campaigns, recipients, delivery);
    }
}
