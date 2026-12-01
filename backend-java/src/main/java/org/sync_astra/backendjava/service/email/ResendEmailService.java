package org.sync_astra.backendjava.service.email;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.CreateEmailResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.sync_astra.backendjava.model.Categories.StatusEmail;
import org.sync_astra.backendjava.model.NotificationAudit;
import org.sync_astra.backendjava.repository.NotificationAuditRepository;

import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class ResendEmailService {

    private static final Pattern SIMPLE_EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final Resend resend;
    private final NotificationAuditRepository notificationAuditRepository;

    @Async
    public CompletableFuture<Boolean> sendEmail(NotificationAudit audit, String to, String subject, String htmlContent) {
        long startNanos = System.nanoTime();
        log.info("Iniciando envío asíncrono de correo a: {}", to);

        NotificationAudit targetAudit = (audit != null && audit.getId() != null)
                ? notificationAuditRepository.findById(audit.getId()).orElse(audit)
                : audit;

        if (targetAudit != null) {
            targetAudit.setProviderName("Resend");
        }

        if (to == null || !SIMPLE_EMAIL_PATTERN.matcher(to.trim()).matches()) {
            log.warn("Envío cancelado por dirección de correo inválida: {}", to);
            markFailed(targetAudit, "Dirección de correo destinatario inválida o vacía.");
            return CompletableFuture.completedFuture(false);
        }

        String normalizedRecipient = to.trim();
        try {
            CreateEmailOptions params = CreateEmailOptions.builder()
                    .from("SyncAstra <alertas@sync-astra.com>")
                    .to(normalizedRecipient)
                    .subject(subject)
                    .html(htmlContent)
                    .build();

            CreateEmailResponse data = resend.emails().send(params);
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            String providerId = data != null ? data.getId() : null;
            log.info("Correo aceptado por Resend para {} en {} ms. ID: {}", normalizedRecipient, elapsedMs, providerId);

            if (targetAudit != null) {
                targetAudit.setProviderId(providerId);
                targetAudit.setStatus(StatusEmail.ENTREGADO);
                targetAudit.setErrorMessage(null);
                notificationAuditRepository.save(targetAudit);
            }
            return CompletableFuture.completedFuture(true);

        } catch (ResendException e) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.error("Fallo de la API de Resend enviando correo a {} tras {} ms: {}", normalizedRecipient, elapsedMs, e.getMessage(), e);
            markFailed(targetAudit, e.getMessage());
            return CompletableFuture.completedFuture(false);

        } catch (Exception e) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.error("Error inesperado en el hilo asíncrono enviando correo a {} tras {} ms: {}", normalizedRecipient, elapsedMs, e.getMessage(), e);
            markFailed(targetAudit, e.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    private void markFailed(NotificationAudit targetAudit, String errorMessage) {
        if (targetAudit == null) {
            return;
        }
        targetAudit.setStatus(StatusEmail.FALLIDO);
        targetAudit.setErrorMessage(truncateError(errorMessage));
        notificationAuditRepository.save(targetAudit);
    }

    private String truncateError(String message) {
        if (message == null) return null;
        return message.length() > 950 ? message.substring(0, 950) : message;
    }
}