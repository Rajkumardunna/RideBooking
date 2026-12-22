/** One GST line from the server, ready to show: "CGST 9% on convenience fee". */
export interface TaxLine { label: string; percent: number; amount: number }

/** The GST lines of a quote, booking or ticket. A server older than the CGST/SGST change sends only one GST amount. */
export function taxLinesOf(q: { taxLines?: TaxLine[] | null; feeGstAmount?: number; feeGst?: number; feeGstPercent?: number; gstLabel?: string; feeLabel?: string }): TaxLine[] {
  if (Array.isArray(q.taxLines)) return q.taxLines;
  const amount = Number(q.feeGstAmount ?? q.feeGst ?? 0), percent = Number(q.feeGstPercent ?? 0);
  if (!(amount > 0)) return [];
  return [{ label: `${q.gstLabel || 'GST'}${percent ? ` ${percent}%` : ''} on ${(q.feeLabel || 'convenience fee').toLowerCase()}`, percent, amount }];
}
