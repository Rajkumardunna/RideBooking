import qrcode from 'qrcode-generator';
import { useMemo } from 'react';

/** A QR code drawn as SVG in the browser (no server call), e.g. for the app download link. */
export function QrCode({ text, size = 148, label }: { text: string; size?: number; label: string }) {
  const path = useMemo(() => {
    const qr = qrcode(0, 'M');
    qr.addData(text);
    qr.make();
    const n = qr.getModuleCount();
    let d = '';
    for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) if (qr.isDark(r, c)) d += `M${c + 1} ${r + 1}h1v1h-1z`;
    return { d, n: n + 2 };
  }, [text]);
  return (
    <svg className="qr-svg" width={size} height={size} viewBox={`0 0 ${path.n} ${path.n}`} role="img" aria-label={label} shapeRendering="crispEdges">
      <rect width={path.n} height={path.n} fill="#fff" />
      <path d={path.d} fill="#0b1324" />
    </svg>
  );
}
