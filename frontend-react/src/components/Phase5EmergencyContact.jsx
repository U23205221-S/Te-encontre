import { useState, useEffect } from 'react';
import {
  PhoneCall,
  ShieldAlert,
  CheckCircle,
  Clock,
  ShieldCheck,
  BellRing,
  Siren,
  Loader2,
  BookOpen,
} from 'lucide-react';
import { fetchPublicAlertStatus, sendPublicSosAlert } from '../lib/api';
import AssistanceGuideDialog from './AssistanceGuideDialog';

const computeRemainingSeconds = (expiresAt) => {
  if (!expiresAt) return 120;
  const diff = Math.ceil((new Date(expiresAt).getTime() - Date.now()) / 1000);
  return Math.max(0, diff);
};

const readQuickCoords = () =>
  new Promise((resolve) => {
    if (!navigator.geolocation) {
      resolve({});
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) =>
        resolve({
          latitude: pos.coords.latitude,
          longitude: pos.coords.longitude,
          gpsAccuracyMeters: pos.coords.accuracy ?? null,
        }),
      () => resolve({}),
      { enableHighAccuracy: true, timeout: 2500, maximumAge: 15000 }
    );
  });

const Phase5EmergencyContact = ({ badgeData, onClose }) => {
  const [polledAssistance, setPolledAssistance] = useState(null);
  const assistance =
    polledAssistance?.alertUuid && polledAssistance.alertUuid === badgeData?.alertUuid
      ? polledAssistance
      : badgeData || {};
  const [timeLeft, setTimeLeft] = useState(() => computeRemainingSeconds(assistance?.expiresAt));
  const [sendingTargetKey, setSendingTargetKey] = useState(null);
  const [sosFeedback, setSosFeedback] = useState(null); // { type: 'success' | 'error', message }
  const [isGuideOpen, setIsGuideOpen] = useState(false);

  const alertUuid = assistance?.alertUuid;
  const alertStatus = assistance?.alertStatus || 'ACTIVE';
  const isConfirmed = alertStatus === 'CONFIRMED';
  const isEscalated = alertStatus === 'ESCALATED';

  useEffect(() => {
    if (isConfirmed || isEscalated) return undefined;
    const tick = setInterval(() => {
      setTimeLeft(computeRemainingSeconds(assistance?.expiresAt));
    }, 1000);
    return () => clearInterval(tick);
  }, [assistance?.expiresAt, isConfirmed, isEscalated]);

  useEffect(() => {
    if (!alertUuid || isConfirmed) return undefined;
    let active = true;

    const pollStatus = async () => {
      try {
        const latest = await fetchPublicAlertStatus(alertUuid);
        if (active && latest) {
          setPolledAssistance(latest);
          if (latest.expiresAt) {
            setTimeLeft(computeRemainingSeconds(latest.expiresAt));
          }
        }
      } catch {
        // Keep current view and retry on next interval
      }
    };

    const pollInterval = setInterval(pollStatus, 4000);
    return () => {
      active = false;
      clearInterval(pollInterval);
    };
  }, [alertUuid, isConfirmed]);

  const handleSendSos = async (targetRole, auxiliaryIndex = 0) => {
    if (!alertUuid || sendingTargetKey) return;
    const key = `${targetRole}-${auxiliaryIndex}`;
    setSendingTargetKey(key);
    setSosFeedback(null);
    try {
      const coords = await readQuickCoords();
      const res = await sendPublicSosAlert(alertUuid, {
        targetRole,
        ...(targetRole === 'AUXILIARY' ? { auxiliaryIndex } : {}),
        ...coords,
      });
      setSosFeedback({
        type: 'success',
        message:
          res?.message ||
          (targetRole === 'PRIMARY'
            ? 'Se ha notificado al apoderado titular. La ubicación fue enviada correctamente.'
            : `Se ha notificado al apoderado auxiliar ${auxiliaryIndex + 1}. La ubicación fue enviada correctamente.`),
      });
    } catch (err) {
      setSosFeedback({
        type: 'error',
        message:
          err.response?.data?.message ||
          'No se pudo enviar la notificación SOS. Intenta nuevamente o usa la llamada directa.',
      });
    } finally {
      setSendingTargetKey(null);
    }
  };

  const formatTime = (seconds) => {
    const safe = Math.max(0, Number(seconds) || 0);
    const m = Math.floor(safe / 60);
    const s = safe % 60;
    return `${m}:${s.toString().padStart(2, '0')}`;
  };

  const firstName = assistance?.firstName || 'Familiar';
  const primaryContact = assistance?.primaryContact;
  const auxiliaryContacts = Array.isArray(assistance?.auxiliaryContacts)
    ? assistance.auxiliaryContacts
    : [];
  const emergencyLineUri = assistance?.emergencyLineUri || 'tel:114';

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-brand-900/50 p-4 backdrop-blur-md">
      <div className="relative my-auto w-full max-w-lg overflow-hidden rounded-2xl border border-surface-border bg-surface-card shadow-2xl">
        <div className="flex items-center justify-between border-b border-surface-border bg-brand-50 px-6 py-4">
          <div className="flex items-center gap-2">
            <CheckCircle className="h-6 w-6 text-brand-500" />
            <div>
              <h3 className="text-lg font-extrabold text-brand-800 md:text-xl">
                ¡Alerta enviada con éxito!
              </h3>
              <p className="text-xs font-semibold text-brand-700">
                Familiar identificado: {firstName}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="text-xl font-bold text-text-muted hover:text-text-primary"
            aria-label="Cerrar"
          >
            ✕
          </button>
        </div>

        <div className="space-y-5 bg-surface-base p-6">
          {sosFeedback ? (
            <div
              role={sosFeedback.type === 'error' ? 'alert' : 'status'}
              aria-live="polite"
              className={`flex items-start gap-2.5 rounded-xl border px-4 py-3 text-xs font-semibold ${
                sosFeedback.type === 'success'
                  ? 'border-emerald-200 bg-emerald-50 text-emerald-800'
                  : 'border-red-200 bg-red-50 text-red-700'
              }`}
            >
              {sosFeedback.type === 'success' ? (
                <CheckCircle className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" aria-hidden="true" />
              ) : (
                <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0 text-red-600" aria-hidden="true" />
              )}
              <span>{sosFeedback.message}</span>
            </div>
          ) : (
            <div className="flex items-start gap-2.5 rounded-xl border border-brand-200 bg-brand-50 px-4 py-3 text-xs font-medium text-brand-800">
              <BellRing className="mt-0.5 h-4 w-4 shrink-0 text-brand-600" aria-hidden="true" />
              <span>
                SOS: envía una notificación con tu ubicación en un mapa al apoderado seleccionado.
              </span>
            </div>
          )}

          <div className="rounded-xl border border-brand-200 bg-brand-50 p-5 text-center">
            <h4 className="mb-4 text-2xl font-black text-brand-900">
              {primaryContact?.label || 'Apoderado Titular'}
            </h4>
            <div className="flex flex-col gap-3 sm:flex-row sm:justify-center">
              {primaryContact?.telUri ? (
                <a
                  href={primaryContact.telUri}
                  className="inline-flex flex-1 items-center justify-center gap-2 rounded-xl bg-brand-600 px-5 py-3.5 font-extrabold text-white shadow-md transition-all hover:bg-brand-700"
                >
                  <PhoneCall className="h-5 w-5" aria-hidden="true" />
                  Llamar al titular
                </a>
              ) : (
                <span className="inline-flex flex-1 items-center justify-center rounded-xl border border-surface-border bg-white px-4 py-3 text-xs font-bold text-text-muted">
                  Sin teléfono disponible
                </span>
              )}
              <button
                type="button"
                disabled={Boolean(sendingTargetKey)}
                onClick={() => handleSendSos('PRIMARY', 0)}
                className="inline-flex flex-1 items-center justify-center gap-2 rounded-xl bg-red-600 px-5 py-3.5 font-extrabold text-white shadow-md transition-all hover:bg-red-700 disabled:opacity-60"
              >
                {sendingTargetKey === 'PRIMARY-0' ? (
                  <Loader2 className="h-5 w-5 animate-spin" aria-hidden="true" />
                ) : (
                  <Siren className="h-5 w-5" aria-hidden="true" />
                )}
                {sendingTargetKey === 'PRIMARY-0' ? 'Enviando...' : 'SOS'}
              </button>
            </div>
          </div>

          {isConfirmed ? (
            <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-5 text-center">
              <ShieldCheck className="mx-auto mb-2 h-8 w-8 text-emerald-600" />
              <h4 className="text-base font-extrabold text-emerald-900">
                La familia recibió la notificación y está en camino
              </h4>
              <p className="mt-1 text-xs font-medium text-emerald-800">
                El apoderado confirmó la recepción de la alerta y el escalamiento automático fue detenido.
              </p>
            </div>
          ) : !isEscalated ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-surface-border bg-surface-muted p-5 text-center">
              <Clock className="mb-2 h-8 w-8 animate-pulse text-brand-500" />
              <p className="mb-2 text-sm font-medium text-text-body">
                Si no hay respuesta del apoderado, se revelarán contactos auxiliares y opciones de emergencia en:
              </p>
              <span className="text-3xl font-black tabular-nums text-text-primary">
                {formatTime(timeLeft)}
              </span>
            </div>
          ) : (
            <div className="space-y-4">
              <div className="flex items-center gap-2 border-b border-surface-border pb-2">
                <ShieldAlert className="h-5 w-5 text-emergency" />
                <h4 className="font-bold text-text-primary">Contactos de Respaldo y Emergencia</h4>
              </div>

              {auxiliaryContacts.length > 0 && (
                <div className="space-y-3">
                  {auxiliaryContacts.map((contact, index) => {
                    const auxIdx = contact.targetIndex ?? index;
                    const auxKey = `AUXILIARY-${auxIdx}`;
                    return (
                      <div
                        key={contact.label || index}
                        className="flex flex-col justify-between gap-3 rounded-lg border border-surface-border bg-surface-base p-4 sm:flex-row sm:items-center"
                      >
                        <div>
                          <p className="font-bold text-text-primary">
                            {contact.label || `Apoderado Auxiliar ${index + 1}`}
                          </p>
                          <p className="text-xs text-text-muted">Línea de respaldo</p>
                        </div>
                        <div className="flex items-center gap-2">
                          {contact.telUri && (
                            <a
                              href={contact.telUri}
                              className="inline-flex items-center justify-center gap-2 rounded-lg border border-surface-border bg-surface-muted px-4 py-2 font-bold text-text-primary transition-colors hover:bg-surface-border"
                            >
                              <PhoneCall className="h-4 w-4" aria-hidden="true" />
                              Llamar
                            </a>
                          )}
                          <button
                            type="button"
                            disabled={Boolean(sendingTargetKey)}
                            onClick={() => handleSendSos('AUXILIARY', auxIdx)}
                            className="inline-flex items-center justify-center gap-1.5 rounded-lg bg-red-600 px-4 py-2 font-extrabold text-white shadow-sm transition-colors hover:bg-red-700 disabled:opacity-60"
                          >
                            {sendingTargetKey === auxKey ? (
                              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                            ) : (
                              <Siren className="h-4 w-4" aria-hidden="true" />
                            )}
                            {sendingTargetKey === auxKey ? 'Enviando...' : 'SOS'}
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-center">
                <p className="mb-3 text-xs font-bold text-red-700">
                  Si no logras comunicarte con ningún familiar (Protocolo PNP):
                </p>
                <a
                  href={emergencyLineUri}
                  className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-red-600 px-6 py-4 text-base font-black text-white shadow-md transition-colors hover:bg-red-700"
                >
                  <PhoneCall className="h-5 w-5" aria-hidden="true" />
                  LLAMAR A LA LÍNEA 114
                </a>
                <p className="mt-2 text-xs text-red-600">
                  Línea gratuita de atención de casos de desaparición de personas vulnerables. Reporta la ubicación actual.
                </p>
              </div>
            </div>
          )}
          <div className="pt-1">
            <button
              type="button"
              onClick={() => setIsGuideOpen(true)}
              className="inline-flex w-full items-center justify-center gap-2 rounded-xl border border-brand-200 bg-white px-4 py-3 text-sm font-extrabold text-brand-800 shadow-sm transition-colors hover:bg-brand-50"
            >
              <BookOpen className="h-4 w-4 text-brand-600" aria-hidden="true" />
              Guía de asistencia
            </button>
          </div>
        </div>
      </div>

      <AssistanceGuideDialog
        open={isGuideOpen}
        onClose={() => setIsGuideOpen(false)}
        emergencyLineUri={emergencyLineUri}
      />
    </div>
  );
};

export default Phase5EmergencyContact;
