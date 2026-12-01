import { useEffect, useId, useRef } from 'react';
import { ArrowLeft, BookOpen, HeartHandshake, MapPin, PhoneCall, ShieldCheck, Users } from 'lucide-react';

const ASSISTANCE_STEPS = [
  {
    icon: HeartHandshake,
    title: '1. Mantén la calma y habla con voz suave',
    detail:
      'Preséntate de forma tranquila, evita movimientos bruscos y transmite seguridad. Si es un menor o adulto mayor desorientado, haz preguntas simples sin presionarlo.',
  },
  {
    icon: MapPin,
    title: '2. Permanece en un lugar público, visible e iluminado',
    detail:
      'Quédate cerca del punto donde lo encontraste (recepción, módulo de seguridad o zona transitada) para que la familia pueda ubicarlos con facilidad.',
  },
  {
    icon: ShieldCheck,
    title: '3. No traslades a la persona a solas ni pidas datos privados',
    detail:
      'Evita moverla a lugares aislados o compartir fotografías en redes sociales. Usa únicamente los canales oficiales de contacto de esta pantalla.',
  },
  {
    icon: Users,
    title: '4. Aguarda la confirmación familiar o apoyo local',
    detail:
      'Si el apoderado confirma recepción, verás el aviso de que está en camino. Si pasan 2 minutos sin respuesta, podrás contactar a los apoderados auxiliares o pedir apoyo al personal de seguridad cercano.',
  },
  {
    icon: PhoneCall,
    title: '5. Si nadie responde o hay riesgo, llama a la Línea 114',
    detail:
      'Comunícate gratuitamente con la Línea 114 de la Policía Nacional del Perú e indica el punto exacto donde se encuentran.',
  },
];

const AssistanceGuideDialog = ({ open, onClose, emergencyLineUri = 'tel:114' }) => {
  const dialogRef = useRef(null);
  const returnButtonRef = useRef(null);
  const onCloseRef = useRef(onClose);
  const titleId = useId();

  useEffect(() => {
    onCloseRef.current = onClose;
  }, [onClose]);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (open && !dialog.open) {
      dialog.showModal();
      returnButtonRef.current?.focus();
    } else if (!open && dialog.open) {
      dialog.close();
    }
  }, [open]);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return undefined;

    const handleClose = () => {
      dialog.returnValue = '';
      onCloseRef.current?.();
    };

    dialog.addEventListener('close', handleClose);

    let cleanupOutside = null;
    if (!('closedBy' in HTMLDialogElement.prototype)) {
      const isOutside = (e) => {
        const rect = dialog.getBoundingClientRect();
        return (
          e.clientX < rect.left ||
          e.clientX > rect.right ||
          e.clientY < rect.top ||
          e.clientY > rect.bottom
        );
      };
      let pressedOutside = false;
      const onPointerDown = (e) => {
        pressedOutside = isOutside(e);
      };
      const onPointerUp = (e) => {
        if (pressedOutside && isOutside(e) && dialog.open) {
          dialog.close();
        }
        pressedOutside = false;
      };
      dialog.addEventListener('pointerdown', onPointerDown);
      dialog.addEventListener('pointerup', onPointerUp);
      cleanupOutside = () => {
        dialog.removeEventListener('pointerdown', onPointerDown);
        dialog.removeEventListener('pointerup', onPointerUp);
      };
    }

    return () => {
      dialog.removeEventListener('close', handleClose);
      cleanupOutside?.();
    };
  }, []);

  const handleCloseClick = () => {
    const dialog = dialogRef.current;
    if (dialog?.open) {
      dialog.close('back');
    } else {
      onCloseRef.current?.();
    }
  };

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby={titleId}
      {...{ closedby: 'any' }}
      className="w-full overflow-visible"
    >
      <div className="flex max-h-[calc(100dvh-2rem)] flex-col overflow-hidden rounded-2xl border border-surface-border bg-white shadow-2xl">
        <div className="flex items-center justify-between border-b border-surface-border bg-brand-50 px-6 py-4">
          <div className="flex items-center gap-2.5">
            <BookOpen className="h-6 w-6 text-brand-600" aria-hidden="true" />
            <div>
              <h1 id={titleId} className="text-lg font-extrabold text-brand-900 md:text-xl">
                Guía de asistencia ciudadana
              </h1>
              <p className="text-xs font-medium text-brand-700">
                Recomendaciones seguras mientras llega la familia o emergencias
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={handleCloseClick}
            className="rounded-full px-2.5 py-1 text-lg font-bold text-text-muted hover:bg-white hover:text-text-primary"
            aria-label="Cerrar guía de asistencia"
          >
            ✕
          </button>
        </div>

        <div className="space-y-3 overflow-y-auto overscroll-contain bg-surface-base p-5">
          {ASSISTANCE_STEPS.map((step) => (
            <div
              key={step.title}
              className="flex items-start gap-3 rounded-xl border border-surface-border bg-white p-4 shadow-sm"
            >
              <div className="mt-0.5 rounded-lg bg-brand-50 p-2 text-brand-600">
                <step.icon className="h-5 w-5" aria-hidden="true" />
              </div>
              <div>
                <h2 className="text-sm font-extrabold text-text-primary">{step.title}</h2>
                <p className="mt-1 text-xs leading-relaxed text-text-body">{step.detail}</p>
              </div>
            </div>
          ))}

          <p className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs font-medium text-amber-900">
            Aviso: Esta guía contiene recomendaciones generales de acompañamiento y seguridad. No sustituye indicaciones médicas ni protocolos oficiales de emergencia.
          </p>
        </div>

        <div className="flex flex-col gap-2.5 border-t border-surface-border bg-white px-6 py-4 sm:flex-row sm:items-center sm:justify-between">
          <a
            href={emergencyLineUri}
            className="inline-flex items-center justify-center gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-2.5 text-sm font-extrabold text-red-700 hover:bg-red-100"
          >
            <PhoneCall className="h-4 w-4" aria-hidden="true" />
            Llamar a la Línea 114
          </a>

          <button
            ref={returnButtonRef}
            type="button"
            onClick={handleCloseClick}
            className="inline-flex items-center justify-center gap-2 rounded-xl bg-brand-600 px-5 py-2.5 text-sm font-extrabold text-white shadow-sm hover:bg-brand-700"
          >
            <ArrowLeft className="h-4 w-4" aria-hidden="true" />
            Regresar
          </button>
        </div>
      </div>
    </dialog>
  );
};

export default AssistanceGuideDialog;
