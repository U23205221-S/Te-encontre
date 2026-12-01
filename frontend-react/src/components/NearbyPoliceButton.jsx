import { useEffect, useRef, useState } from 'react';
import { ExternalLink, Loader2, MapPin, ShieldAlert } from 'lucide-react';

const GENERAL_POLICE_SEARCH_URL = 'https://www.google.com/maps/search/estaciones+de+policia+cercanas';

const NearbyPoliceButton = ({ compact = false }) => {
  const [locating, setLocating] = useState(false);
  const [notice, setNotice] = useState(null); // { message: string, showFallbackLink: boolean }
  const [lastMapsUrl, setLastMapsUrl] = useState(null);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const handleOpenNearbyPolice = () => {
    if (locating) return;
    setNotice(null);
    setLastMapsUrl(null);

    if (typeof navigator !== 'undefined' && navigator.onLine === false) {
      setNotice({
        message: 'Sin conexión a Internet. Conéctate para consultar las estaciones de policía cercanas en Google Maps.',
        showFallbackLink: false,
      });
      return;
    }

    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      setNotice({
        message: 'Tu navegador no soporta geolocalización. Puedes abrir la búsqueda general en Google Maps.',
        showFallbackLink: true,
      });
      return;
    }

    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      (position) => {
        if (!mountedRef.current) return;
        setLocating(false);
        const { latitude, longitude } = position.coords;
        const mapsUrl = `https://www.google.com/maps/search/estaciones+de+policia+cercanas/@${latitude},${longitude},15z`;
        setLastMapsUrl(mapsUrl);
        window.open(mapsUrl, '_blank', 'noopener,noreferrer');
      },
      (err) => {
        if (!mountedRef.current) return;
        setLocating(false);
        if (err?.code === 1) {
          setNotice({
            message:
              'Habilita los permisos de ubicación en tu navegador para ver las estaciones de policía más cercanas a tu ubicación actual.',
            showFallbackLink: true,
          });
        } else {
          setNotice({
            message:
              'No pudimos obtener tu ubicación actual en este momento. Puedes intentar nuevamente o abrir la búsqueda general en Google Maps.',
            showFallbackLink: true,
          });
        }
      },
      { enableHighAccuracy: true, timeout: 8000, maximumAge: 30000 }
    );
  };

  return (
    <div className={compact ? 'inline-flex flex-col items-end gap-2' : 'flex flex-col gap-2'}>
      <button
        type="button"
        onClick={handleOpenNearbyPolice}
        disabled={locating}
        className={
          compact
            ? 'inline-flex items-center gap-1.5 rounded-module border border-brand-200 bg-brand-50 px-3.5 py-2 text-xs font-bold text-brand-800 hover:bg-brand-100 disabled:opacity-60'
            : 'inline-flex items-center justify-center gap-2 rounded-xl border border-brand-200 bg-brand-50 px-4 py-2.5 text-sm font-extrabold text-brand-800 shadow-sm hover:bg-brand-100 disabled:opacity-60'
        }
      >
        {locating ? (
          <Loader2 size={compact ? 14 : 16} className="animate-spin" aria-hidden="true" />
        ) : (
          <MapPin size={compact ? 14 : 16} aria-hidden="true" />
        )}
        <span>{locating ? 'Ubicando comisarías...' : 'Estaciones de policía cercanas'}</span>
        <ExternalLink size={compact ? 12 : 14} aria-hidden="true" />
      </button>

      {lastMapsUrl && (
        <a
          href={lastMapsUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="inline-flex items-center gap-1 text-xs font-bold text-brand-700 underline hover:text-brand-900"
        >
          Abrir en Google Maps
          <ExternalLink size={12} aria-hidden="true" />
        </a>
      )}

      {notice && (
        <div
          role="alert"
          className="max-w-md rounded-xl border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-left text-xs font-medium text-amber-900"
        >
          <div className="flex items-start gap-2">
            <ShieldAlert size={15} className="mt-0.5 shrink-0 text-amber-700" aria-hidden="true" />
            <div className="space-y-1.5">
              <p>{notice.message}</p>
              {notice.showFallbackLink && (
                <a
                  href={GENERAL_POLICE_SEARCH_URL}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 font-bold text-brand-700 underline hover:text-brand-900"
                >
                  Abrir búsqueda general en Google Maps
                  <ExternalLink size={12} aria-hidden="true" />
                </a>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default NearbyPoliceButton;
