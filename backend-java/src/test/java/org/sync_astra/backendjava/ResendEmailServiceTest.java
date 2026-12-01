package org.sync_astra.backendjava;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.Emails;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.CreateEmailResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sync_astra.backendjava.model.Categories.StatusEmail;
import org.sync_astra.backendjava.model.NotificationAudit;
import org.sync_astra.backendjava.repository.NotificationAuditRepository;
import org.sync_astra.backendjava.service.email.ResendEmailService;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResendEmailServiceTest {

    @Mock
    private Resend resend;

    @Mock
    private Emails emails;

    @Mock
    private NotificationAuditRepository notificationAuditRepository;

    private ResendEmailService resendEmailService;

    @BeforeEach
    void setUp() {
        resendEmailService = new ResendEmailService(resend, notificationAuditRepository);
    }

    @Test
    void sendEmail_validRecipient_marksAuditDeliveredWithProviderId() throws Exception {
        NotificationAudit audit = NotificationAudit.builder()
                .id(1L).entity("GUARDIANS").entityUuid(UUID.randomUUID())
                .emailSend("apoderado@example.com").status(StatusEmail.PENDIENTE).build();
        CreateEmailResponse response = mock(CreateEmailResponse.class);
        when(response.getId()).thenReturn("re_123456");
        when(notificationAuditRepository.findById(1L)).thenReturn(Optional.of(audit));
        when(resend.emails()).thenReturn(emails);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(response);

        Boolean sent = resendEmailService.sendEmail(audit, " apoderado@example.com ", "Alerta SOS", "<p>Hola</p>").join();

        assertTrue(sent);
        assertEquals(StatusEmail.ENTREGADO, audit.getStatus());
        assertEquals("re_123456", audit.getProviderId());
        assertEquals("Resend", audit.getProviderName());
        assertNull(audit.getErrorMessage());
        verify(notificationAuditRepository).save(audit);
    }

    @Test
    void sendEmail_resendApiFailure_marksAuditFailedWithoutThrowing() throws Exception {
        NotificationAudit audit = NotificationAudit.builder()
                .id(2L).entity("GUARDIANS").entityUuid(UUID.randomUUID())
                .emailSend("apoderado@example.com").status(StatusEmail.PENDIENTE).build();
        when(notificationAuditRepository.findById(2L)).thenReturn(Optional.of(audit));
        when(resend.emails()).thenReturn(emails);
        when(emails.send(any(CreateEmailOptions.class))).thenThrow(new ResendException("Rate limit exceeded"));

        Boolean sent = resendEmailService.sendEmail(audit, "apoderado@example.com", "Alerta SOS", "<p>Hola</p>").join();

        assertFalse(sent);
        assertEquals(StatusEmail.FALLIDO, audit.getStatus());
        assertNotNull(audit.getErrorMessage());
        assertTrue(audit.getErrorMessage().contains("Rate limit exceeded"));
        verify(notificationAuditRepository).save(audit);
    }

    @Test
    void sendEmail_invalidRecipient_skipsProviderAndMarksAuditFailed() {
        NotificationAudit audit = NotificationAudit.builder()
                .id(3L).entity("GUARDIANS").entityUuid(UUID.randomUUID())
                .emailSend("correo-invalido").status(StatusEmail.PENDIENTE).build();
        when(notificationAuditRepository.findById(3L)).thenReturn(Optional.of(audit));

        Boolean sent = resendEmailService.sendEmail(audit, "correo-invalido", "Alerta SOS", "<p>Hola</p>").join();

        assertFalse(sent);
        assertEquals(StatusEmail.FALLIDO, audit.getStatus());
        assertNotNull(audit.getErrorMessage());
        verifyNoInteractions(resend);
        verify(notificationAuditRepository).save(audit);
    }
}
