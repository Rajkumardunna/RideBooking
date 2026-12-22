// End-to-end check of bus money flows against a running TESTING backend (real API, real database, sandbox payments):
// convenience fee + GST, offers, tickets (per seat and whole booking: page, PDF, QR, boarding scan),
// and every cancel / refund path (customer full/partial at each refund tier, fee refund switches,
// Admin override, operator and Admin trip cancel, birthday offer, departed / boarded / already cancelled guards, role limits).
//
//   node tests/e2e/booking-cancel-refund-e2e.mjs [http://localhost:8080]
//
// It changes BUS_FEES and BIRTHDAY settings (and one test customer's date of birth), and pauses the test operator's price rules, while it runs and puts them back at the end. It adds "E2E" buses, routes and trips.

const BASE = (process.argv[2] || 'http://localhost:8080').replace(/\/$/, '');
const PASSWORD = process.env.RB_TEST_ACCOUNT_PASSWORD || 'Test@12345';
const A = { superAdmin: '9000000001', cityAdmin: '9000000002', supportAdmin: '9000000003', operator: '9000000010',
  operatorBoarding: '9000000011', customer: '9000000020', customer2: '9000000021' };

let passed = 0;
const failures = [];
const log = (s) => console.log(s);
function check(name, ok, detail = '') {
  if (ok) { passed++; log(`  ok   ${name}`); } else { failures.push(name); log(`  FAIL ${name} ${detail}`); }
}
async function raw(method, path, token, body, headers = {}) {
  return fetch(BASE + path, { method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}), ...headers },
    body: body === undefined ? undefined : JSON.stringify(body) });
}
async function call(method, path, token, body, headers) {
  const res = await raw(method, path, token, body, headers);
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { status: res.status, data };
}
const get = (p, t) => call('GET', p, t);
const post = (p, t, b, h) => call('POST', p, t, b ?? {}, h);
const put = (p, t, b) => call('PUT', p, t, b);
const n = (v) => Math.round(Number(v ?? 0) * 100) / 100;
const sum = (xs, f) => n(xs.reduce((a, x) => a + Number(f(x) ?? 0), 0));
const j = (x) => JSON.stringify(x)?.slice(0, 300);
async function login(phone) {
  const r = await post('/api/auth/login', null, { phone, password: PASSWORD, device: { deviceId: 'e2e-money', deviceName: 'E2E money', platform: 'WEB' } });
  if (r.status !== 200) throw new Error(`login ${phone} -> ${r.status}`);
  return r.data.accessToken;
}
const uniq = Date.now().toString(36).slice(-5).toUpperCase();

async function main() {
  const cfg = await get('/api/public/app-config');
  if (cfg.status !== 200 || cfg.data.environment !== 'TESTING') throw new Error('Refusing: backend is not the TESTING environment');
  const T = {};
  for (const [k, p] of Object.entries(A)) T[k] = await login(p);
  const sa = T.superAdmin, op = T.operator, cu = T.customer;

  // ---------------------------------------------------------------- settings: fee Rs 20 per seat + 18% GST on the fee
  log('\n1. Admin turns on convenience fee (Rs 20/seat) and GST 18% on the fee');
  const feeKeys = ['bus.convenience_fee.enabled', 'bus.convenience_fee.type', 'bus.convenience_fee.value', 'bus.fee_gst.enabled',
    'bus.fee_gst.percent', 'bus.convenience_fee.refund_on_customer_cancel', 'bus.convenience_fee.refund_on_admin_cancel', 'bus.convenience_fee.refund_on_trip_cancel'];
  const before = Object.fromEntries(((await get('/api/admin/settings?category=BUS_FEES', sa)).data ?? []).map((s) => [s.key ?? s.settingKey, s.value ?? s.settingValue]));
  check('BUS_FEES settings are listed for Super Admin', feeKeys.every((k) => k in before), j(Object.keys(before)));
  const setS = async (k, v) => put(`/api/admin/settings/${k}`, sa, { value: String(v), reason: 'e2e money check' });
  check('City Admin cannot change fee settings', (await put('/api/admin/settings/bus.convenience_fee.value', T.cityAdmin, { value: '1', reason: 'x' })).status === 403);
  for (const [k, v] of [['bus.convenience_fee.enabled', true], ['bus.convenience_fee.type', 'PER_SEAT'], ['bus.convenience_fee.value', 20],
    ['bus.fee_gst.enabled', true], ['bus.fee_gst.percent', 18], ['bus.convenience_fee.refund_on_customer_cancel', false],
    ['bus.convenience_fee.refund_on_admin_cancel', true], ['bus.convenience_fee.refund_on_trip_cancel', true]]) {
    const r = await setS(k, v);
    if (r.status !== 200) check(`set ${k}`, false, j(r.data));
  }

  // The amounts below expect the plain base fare. Automatic price rules (e.g. weekend +10%) depend on the travel day, so they pause here.
  const pausedRules = ((await get('/api/operator/pricing-rules', op)).data ?? []).filter((r) => r.active);
  for (const r of pausedRules) {
    const x = await put(`/api/operator/pricing-rules/${r.id}`, op, { ...r, active: false });
    if (x.status !== 200) check(`pause price rule ${r.name}`, false, j(x.data));
  }

  try {
    // ---------------------------------------------------------------- operator inventory
    log('\n2. Operator adds buses, route and trips at each refund tier');
    const cities = (await get('/api/public/cities')).data;
    const hyd = cities.find((c) => c.name === 'Hyderabad'), vja = cities.find((c) => c.name === 'Vijayawada');
    const layouts = (await get('/api/operator/layouts', op)).data;
    const layout = layouts[0].layout ?? layouts[0];
    const mkBus = async (i) => (await post('/api/operator/buses', op, { registrationNumber: `TS10M${uniq.slice(-3)}${i}`, name: `E2E Money ${uniq}-${i}`,
      ac: true, seatType: 'SEATER', layoutId: layout.id, amenities: [], gpsEnabled: true, active: true })).data;
    const buses = [];
    for (let i = 0; i < 6; i++) buses.push(await mkBus(i));
    check('6 test buses added', buses.every((b) => b?.id), j(buses));
    const route = await post('/api/operator/routes', op, { fromCityId: hyd.id, toCityId: vja.id, distanceKm: 275, durationMinutes: 330, stops: [
      { cityId: hyd.id, name: `E2E M Ameerpet ${uniq}`, address: 'Ameerpet', latitude: 17.4375, longitude: 78.4483, stopType: 'BOARDING', minutesFromStart: 0 },
      { cityId: vja.id, name: `E2E M PNBS ${uniq}`, address: 'PNBS', latitude: 16.5094, longitude: 80.6181, stopType: 'DROPPING', minutesFromStart: 330 }] });
    const routeId = route.data?.route?.id ?? route.data?.id;
    check('route added', !!routeId, j(route.data));
    const H = 3600e3;
    const mkTrip = async (bus, hours, fare = 500) => {
      const dep = new Date(Math.ceil((Date.now() + hours * H) / 60e3) * 60e3);
      const r = await post('/api/operator/trips', op, { routeId, busId: bus.id, departureAt: dep.toISOString(), baseFare: fare });
      if (r.status !== 200) check(`trip in ${hours} h`, false, j(r.data));
      return r.data;
    };
    const tFar = await mkTrip(buses[0], 96), t30 = await mkTrip(buses[1], 30), t15 = await mkTrip(buses[2], 15), t6 = await mkTrip(buses[3], 6),
      t2 = await mkTrip(buses[4], 2), tCancel = await mkTrip(buses[5], 72);
    const tripDetail = (await get(`/api/public/bus/trips/${tFar.id}`)).data;
    const bStop = tripDetail.boardingPoints[0].id, dStop = tripDetail.droppingPoints[0].id;

    const seatsOf = async (tripId) => (await get(`/api/public/bus/trips/${tripId}/seats`)).data;
    const book = async (trip, count, token = cu, extra = {}) => {
      const free = (await seatsOf(trip.id)).filter((s) => s.status === 'AVAILABLE' && !s.ladiesOnly && !s.genderOnly?.match?.(/FEMALE/)).slice(0, count).map((s) => s.seatNumber);
      await post(`/api/bus/trips/${trip.id}/lock`, token, { seats: free });
      const req = { tripId: trip.id, boardingStopId: bStop, droppingStopId: dStop, ...extra,
        passengers: free.map((s, i) => ({ seatNumber: s, name: `E2E Pax ${i + 1}`, age: 30 + i, gender: 'MALE' })) };
      const q = await post('/api/bus/bookings/quote', token, req);
      const b = await post('/api/bus/bookings', token, req);
      if (b.status !== 200) { check(`book ${count} seats on trip ${trip.id}`, false, j(b.data)); return { quote: q.data }; }
      const pay = await post(`/api/bus/bookings/${b.data.id}/pay`, token, { method: 'UPI' }, { 'Idempotency-Key': `m-${uniq}-${b.data.id}` });
      const done = await post(`/api/payments/${pay.data.paymentRef}/sandbox/complete`, token, { success: true });
      if (done.status !== 200) check('sandbox payment', false, j(done.data));
      return { quote: q.data, booking: (await get(`/api/bus/bookings/${b.data.id}`, token)).data, paymentRef: pay.data.paymentRef };
    };

    // ---------------------------------------------------------------- offer + fee/GST on quote and booking
    log('\n3. Offer, fee and GST on the fare');
    const code = `E2EM${uniq}`;
    const offer = await post('/api/admin/bus/offers', sa, { code, title: 'E2E flat 50', description: 'test', offerType: 'PROMO', discountType: 'FLAT',
      discountValue: 50, minAmount: 0, validFrom: new Date(Date.now() - H).toISOString(), validTo: new Date(Date.now() + 30 * 24 * H).toISOString(),
      active: true, reason: 'e2e' });
    check('Admin creates a FLAT Rs 50 offer', offer.status === 200, j(offer.data));
    const pubOffers = await get('/api/public/bus/offers');
    check('offer is listed for customers', JSON.stringify(pubOffers.data).includes(code), j(pubOffers.data));
    const B1 = await book(tFar, 3, cu, { offerCode: code });
    const q = B1.quote;
    check('quote: fee = 3 x Rs 20 = 60', n(q?.convenienceFee) === 60, j(q));
    check('quote: GST 18% on fee = 10.80', n(q?.feeGstAmount) === 10.8 && n(q?.feeGstPercent) === 18, j(q));
    check('quote: offer Rs 50 off', n(q?.offerDiscount) === 50, j(q));
    check('quote: total = 1500 - 50 + 60 + 10.80 = 1520.80', n(q?.totalAmount) === 1520.8, j(q));
    check('quote: fee and GST labels come from settings', q?.feeLabel === 'Convenience fee' && q?.gstLabel === 'GST', j(q));
    const bk = B1.booking;
    check('booking confirmed after sandbox payment', bk?.status === 'CONFIRMED', j(bk));
    check('booking total matches quote', n(bk?.totalAmount) === n(q?.totalAmount), `${bk?.totalAmount} vs ${q?.totalAmount}`);
    check('seat fee shares add up to the fee', sum(bk.passengers, (p) => p.feeShare) === 60, j(bk.passengers));
    check('seat GST shares add up to the GST', sum(bk.passengers, (p) => p.feeGstShare) === 10.8, j(bk.passengers));
    check('seat paid amounts = fares after offer (1450)', sum(bk.passengers, (p) => p.paidAmount) === 1450, j(bk.passengers));
    const pay1 = (await get(`/api/payments/${B1.paymentRef}`, cu)).data?.payment;
    check('payment amount = booking total', n(pay1?.amount) === n(bk.totalAmount), j(pay1));

    // ---------------------------------------------------------------- tickets
    log('\n4. Tickets: page, PDF, QR for one seat and for the whole booking');
    const p0 = bk.passengers[0];
    const tk = await get(`/api/public/tickets/${p0.qrToken}`);
    check('single ticket page opens', tk.status === 200 && JSON.stringify(tk.data).includes(p0.seatNumber), j(tk.data));
    const pdf1 = await raw('GET', `/api/public/tickets/${p0.qrToken}/ticket.pdf`);
    const pdf1b = Buffer.from(await pdf1.arrayBuffer());
    check('single ticket PDF is a PDF', pdf1.status === 200 && pdf1b.subarray(0, 4).toString() === '%PDF', String(pdf1.status));
    const qr1 = await raw('GET', `/api/public/tickets/${p0.qrToken}/qr.png`);
    check('single ticket QR is a PNG', qr1.status === 200 && (qr1.headers.get('content-type') || '').includes('png'));
    const qrMine = await raw('GET', `/api/bus/tickets/${p0.id}/qr.png`, cu);
    check('ticket holder gets QR in app', qrMine.status === 200);
    check('another customer cannot get my QR', (await raw('GET', `/api/bus/tickets/${p0.id}/qr.png`, T.customer2)).status === 404);
    const bt = await get(`/api/public/booking-tickets/${bk.ticketToken}`);
    check('booking ticket (all seats) opens and is valid', bt.status === 200 && bt.data?.valid === true, j(bt.data));
    check('booking ticket lists all 3 seats', (bt.data?.tickets ?? bt.data?.passengers ?? bt.data?.seats ?? []).length === 3, j(bt.data));
    check('booking ticket shows fee and GST', JSON.stringify(bt.data).includes('Convenience fee') || n(bt.data?.convenienceFee) === 60, j(bt.data));
    const bpdf = await raw('GET', `/api/public/booking-tickets/${bk.ticketToken}/tickets.pdf`);
    check('booking PDF is a PDF', bpdf.status === 200 && Buffer.from(await bpdf.arrayBuffer()).subarray(0, 4).toString() === '%PDF');
    check('booking QR is a PNG', (await raw('GET', `/api/public/booking-tickets/${bk.ticketToken}/qr.png`)).status === 200);
    check('unknown ticket token -> 404', (await get('/api/public/tickets/NOPE-NOT-A-TOKEN')).status === 404);

    // ---------------------------------------------------------------- customer cancel, refund tiers, fee switch
    log('\n5. Customer cancels: partial, refund tier, fee not refunded (switch off)');
    const prev = await post(`/api/bus/bookings/${bk.id}/cancel/preview`, cu, { passengerIds: [p0.id] });
    check('preview at 96 h = 90%', prev.data?.passengers?.[0]?.refundPercent === 90, j(prev.data));
    const exp0 = n(Math.floor(Number(p0.paidAmount) * 90) / 100);
    check('preview refund = 90% of fare only (fee kept)', n(prev.data?.totalRefund) === exp0 && n(prev.data?.passengers?.[0]?.feeRefund) === 0, j(prev.data));
    check('preview does not cancel', (await get(`/api/bus/bookings/${bk.id}`, cu)).data.status === 'CONFIRMED');
    check('other customer cannot preview or cancel', (await post(`/api/bus/bookings/${bk.id}/cancel`, T.customer2, { passengerIds: [p0.id] })).status === 404);
    const c1 = await post(`/api/bus/bookings/${bk.id}/cancel`, cu, { passengerIds: [p0.id], reason: 'plan changed' });
    check('customer cancels one seat', c1.status === 200 && c1.data.bookingStatus === 'PARTIALLY_CANCELLED', j(c1.data));
    check('refund matches preview', n(c1.data?.totalRefund) === n(prev.data?.totalRefund), j(c1.data));
    check('sandbox refund completed', c1.data?.refundStatus === 'COMPLETED', j(c1.data));
    check('cancelled seat is free again', (await seatsOf(tFar.id)).find((s) => s.seatNumber === p0.seatNumber)?.status === 'AVAILABLE');
    check('cancelled seat QR stops working', (await raw('GET', `/api/bus/tickets/${p0.id}/qr.png`, cu)).status === 409);
    const tkAfter = await get(`/api/public/tickets/${p0.qrToken}`);
    check('cancelled ticket page says not valid', tkAfter.status !== 200 || tkAfter.data?.valid === false, j(tkAfter.data));
    const bt2 = await get(`/api/public/booking-tickets/${bk.ticketToken}`);
    check('booking ticket still valid for the other 2 seats', bt2.data?.valid === true, j(bt2.data));
    check('cancelling the same seat again is refused', (await post(`/api/bus/bookings/${bk.id}/cancel`, cu, { passengerIds: [p0.id] })).status === 400);

    log('\n6. Admin turns on "refund fee on customer cancel"; second seat');
    await setS('bus.convenience_fee.refund_on_customer_cancel', true);
    const p1 = bk.passengers[1];
    const c2 = await post(`/api/bus/bookings/${bk.id}/cancel`, cu, { passengerIds: [p1.id] });
    const fee1 = n(Number(p1.feeShare) + Number(p1.feeGstShare));
    check('fee + GST refunded at 90% when switch on', n(c2.data?.passengers?.[0]?.feeRefund) === n(Math.floor(fee1 * 90) / 100), j(c2.data));
    const payAfter = (await get(`/api/payments/${B1.paymentRef}`, cu)).data?.payment;
    check('payment shows partly refunded total', payAfter?.status === 'PARTIALLY_REFUNDED' && n(payAfter?.refundedAmount) === n(Number(c1.data.totalRefund) + Number(c2.data.totalRefund)), j(payAfter));

    log('\n7. Boarding: booking QR boards remaining seat; boarded seat cannot be cancelled');
    const scan = await post('/api/operator/boarding/scan', T.operatorBoarding, { tripId: tFar.id, qr: bk.ticketQrContent });
    check('boarding staff scans booking QR', scan.status === 200 && /BOARDED|OK|VALID/i.test(scan.data?.result ?? ''), j(scan.data));
    check('scan boards only the valid seat (1)', (scan.data?.seats ?? []).filter((s) => /BOARDED|OK/i.test(s.result)).length === 1, j(scan.data));
    const scanAgain = await post('/api/operator/boarding/scan', T.operatorBoarding, { tripId: tFar.id, qr: bk.ticketQrContent });
    check('second scan says already boarded', scanAgain.status === 200 && !/^BOARDED$/.test(scanAgain.data?.result ?? ''), j(scanAgain.data));
    const p2 = bk.passengers[2];
    const cb = await post(`/api/bus/bookings/${bk.id}/cancel`, cu, { passengerIds: [p2.id] });
    check('boarded seat cannot be cancelled', cb.status === 409 && cb.data?.code === 'ALREADY_BOARDED', j(cb.data));
    const scanWrongTrip = await post('/api/operator/boarding/scan', T.operatorBoarding, { tripId: t30.id, qr: p2.qrContent });
    check('ticket scanned on another trip is rejected', scanWrongTrip.status !== 200 || !/^BOARDED$/.test(scanWrongTrip.data?.result ?? ''), j(scanWrongTrip.data));

    // refund tiers
    log('\n8. Refund % at every tier (30 h, 15 h, 6 h, 2 h)');
    for (const [t, pct] of [[t30, 75], [t15, 50], [t6, 25], [t2, 0]]) {
      const B = await book(t, 1);
      if (!B.booking) continue;
      const r = await post(`/api/bus/bookings/${B.booking.id}/cancel`, cu, {});
      const line = r.data?.passengers?.[0];
      check(`cancel ${Math.round((new Date(t.departureAt) - Date.now()) / H)} h before -> ${pct}%`, r.status === 200 && line?.refundPercent === pct, j(r.data));
      if (pct === 0) check('0% refund: no refund made, booking cancelled', n(r.data?.totalRefund) === 0 && r.data?.refundStatus === 'NONE' && r.data?.bookingStatus === 'CANCELLED', j(r.data));
      else check(`${pct}%: fee refunded at same % (switch on)`, n(line?.feeRefund) === n(Math.floor((20 + 3.6) * pct) / 100), j(line));
    }

    log('\n9. Departed bus: customer cannot cancel');
    const Bd = await book(t2, 1);
    await post(`/api/operator/trips/${t2.id}/status`, op, { status: 'DEPARTED' });
    const cd = await post(`/api/bus/bookings/${Bd.booking?.id}/cancel`, cu, {});
    check('cancel after departure refused', cd.status === 409 && cd.data?.code === 'TRIP_DEPARTED', j(cd.data));

    // ---------------------------------------------------------------- admin override
    log('\n10. Admin override cancel (any %, reason needed, roles)');
    await setS('bus.convenience_fee.refund_on_customer_cancel', false);
    const B2 = await book(tFar, 2);
    const ap = B2.booking.passengers;
    check('City Admin cannot override-cancel a booking', (await post(`/api/admin/bus/bookings/${B2.booking.id}/cancel`, T.cityAdmin, { refundPercent: 100, reason: 'x' })).status === 403);
    check('Operator cannot use admin cancel', (await post(`/api/admin/bus/bookings/${B2.booking.id}/cancel`, op, { refundPercent: 100, reason: 'x' })).status === 403);
    check('reason is required', (await post(`/api/admin/bus/bookings/${B2.booking.id}/cancel`, T.supportAdmin, { refundPercent: 50, reason: '' })).status === 400);
    check('refund % over 100 refused', (await post(`/api/admin/bus/bookings/${B2.booking.id}/cancel`, T.supportAdmin, { refundPercent: 150, reason: 'x' })).status === 400);
    const ac = await post(`/api/admin/bus/bookings/${B2.booking.id}/cancel`, T.supportAdmin, { passengerIds: [ap[0].id], refundPercent: 50, reason: 'bus AC broken (e2e)' });
    check('Support Admin cancels one seat at 50%', ac.status === 200 && ac.data?.passengers?.[0]?.refundPercent === 50, j(ac.data));
    check('admin cancel refunds fee at 50% (admin switch on)', n(ac.data?.passengers?.[0]?.feeRefund) === n(Math.floor((20 + 3.6) * 50) / 100), j(ac.data));
    const ac2 = await post(`/api/admin/bus/bookings/${B2.booking.id}/cancel`, sa, { refundPercent: 100, reason: 'full refund (e2e)' });
    check('Super Admin cancels the rest at 100% incl fee', ac2.status === 200 && ac2.data?.bookingStatus === 'CANCELLED' && n(ac2.data?.passengers?.[0]?.feeRefund) === 23.6, j(ac2.data));
    const pay2 = (await get(`/api/payments/${B2.paymentRef}`, cu)).data?.payment;
    check('payment fully refunded? (50% seat + 100% seat < total, so PARTIALLY_REFUNDED)', pay2?.status === 'PARTIALLY_REFUNDED', j(pay2));
    const refunds = await get('/api/admin/payments/refunds', sa);
    check('Admin refunds list shows the refunds', JSON.stringify(refunds.data).includes(B2.booking.bookingRef), j(refunds.data));

    // ---------------------------------------------------------------- trip cancel
    log('\n11. Operator cancels a whole trip: 100% refund incl. fee');
    const B3 = await book(tCancel, 2);
    const B4 = await book(tCancel, 1, T.customer2);
    check('trip cancel needs a reason', (await post(`/api/operator/trips/${tCancel.id}/cancel`, op, { reason: '' })).status === 400);
    check('boarding staff cannot cancel a trip', (await post(`/api/operator/trips/${tCancel.id}/cancel`, T.operatorBoarding, { reason: 'x' })).status === 403);
    const tc = await post(`/api/operator/trips/${tCancel.id}/cancel`, op, { reason: 'bus breakdown (e2e)' });
    const expTot = n(Number(B3.booking.totalAmount) + Number(B4.booking.totalAmount));
    check('trip cancel refunds 3 tickets, total = both bookings in full', tc.status === 200 && tc.data?.ticketsRefunded === 3 && n(tc.data?.totalRefund) === expTot, j(tc.data) + ' expected ' + expTot);
    const b3 = (await get(`/api/bus/bookings/${B3.booking.id}`, cu)).data;
    check('booking now CANCELLED, payment REFUNDED', b3.status === 'CANCELLED' && b3.paymentStatus === 'REFUNDED', `${b3.status} ${b3.paymentStatus}`);
    check('customer cannot cancel again', (await post(`/api/bus/bookings/${B3.booking.id}/cancel`, cu, {})).status === 409);
    check('cancelled trip seats are not bookable', await (async () => { const s = await get(`/api/public/bus/trips/${tCancel.id}/seats`); return s.status === 404 || (Array.isArray(s.data) && s.data.every((x) => x.status !== "AVAILABLE")); })());
    check('trip cannot be cancelled twice', (await post(`/api/operator/trips/${tCancel.id}/cancel`, op, { reason: 'again' })).status === 409);
    check('booking ticket of a cancelled trip is not valid', (await get(`/api/public/booking-tickets/${B3.booking.ticketToken}`)).data?.valid === false);

    log('\n12. Admin trip cancel: roles and city limits');
    const Bt = await book(t30, 1);
    check('Support Admin cannot cancel a trip', (await post(`/api/admin/bus/trips/${t30.id}/cancel`, T.supportAdmin, { reason: 'x' })).status === 403);
    const blr = cities.find((c) => c.name === 'Bengaluru'), maa = cities.find((c) => c.name === 'Chennai');
    const route2 = await post('/api/operator/routes', op, { fromCityId: blr.id, toCityId: maa.id, distanceKm: 350, durationMinutes: 360, stops: [
      { cityId: blr.id, name: `E2E M Majestic ${uniq}`, address: 'Majestic', latitude: 12.9767, longitude: 77.5713, stopType: 'BOARDING', minutesFromStart: 0 },
      { cityId: maa.id, name: `E2E M Koyambedu ${uniq}`, address: 'CMBT', latitude: 13.0694, longitude: 80.1948, stopType: 'DROPPING', minutesFromStart: 360 }] });
    const r2 = route2.data?.route?.id ?? route2.data?.id;
    const bus7 = await mkBus(7);
    const tOther = (await post('/api/operator/trips', op, { routeId: r2, busId: bus7.id, departureAt: new Date(Date.now() + 50 * H).toISOString(), baseFare: 600 })).data;
    const ca = await post(`/api/admin/bus/trips/${tOther.id}/cancel`, T.cityAdmin, { reason: 'not my city (e2e)' });
    check('City Admin (Hyderabad) cannot cancel a Bengaluru-Chennai trip', ca.status === 403, `(got ${ca.status}) ${j(ca.data)}`);
    const sac = await post(`/api/admin/bus/trips/${t30.id}/cancel`, T.cityAdmin, { reason: 'road closed (e2e)' });
    check('City Admin cancels a trip in their city, 100% refund', sac.status === 200 && sac.data?.ticketsRefunded === 1 && n(sac.data?.totalRefund) === n(Bt.booking.totalAmount), j(sac.data));

    log('\n13. Birthday offer: 50% off one ticket, once, and refunds on what was paid');
    const bdayBefore = Object.fromEntries(((await get('/api/admin/settings?category=BIRTHDAY', sa)).data ?? []).map((s) => [s.key ?? s.settingKey, s.value ?? s.settingValue]));
    const me2 = (await get('/api/me', T.customer2)).data;
    const [y, m, d] = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' }).split('-');
    const fixDob = (dob, token = T.supportAdmin) => put(`/api/admin/users/${me2.id}/date-of-birth`, token, { dateOfBirth: dob, reason: 'e2e birthday check' });
    try {
      check('the offer is off by default', bdayBefore['bus.birthday.enabled'] === 'false', j(bdayBefore));
      check('customer cannot change a saved date of birth', (await put('/api/me', T.customer2, { dateOfBirth: '1991-02-03' })).status === 409);
      check('Support Admin can correct it', (await fixDob(`2000-${m}-${d}`)).status === 200);
      const off = await book(tFar, 1, T.customer2);
      check('offer off: no discount', n(off.quote?.birthdayDiscount) === 0, j(off.quote));
      await setS('bus.birthday.enabled', true);
      await setS('bus.birthday.max_discount', 200);
      const B = await book(tFar, 2, T.customer2);
      const paid = B.booking;
      check('2 seats: discount on one ticket, capped at Rs 200', n(B.quote?.birthdayDiscount) === 200, j(B.quote));
      check('total = fares - 200 + fee + GST', n(paid.totalAmount) === n(sum(paid.passengers, (p) => p.fare) - 200 + 40 + 7.2), j(paid));
      check('second booking gets none', n((await book(tFar, 1, T.customer2)).quote?.birthdayDiscount) === 0);
      const c1 = await post(`/api/bus/bookings/${paid.id}/cancel`, T.customer2, { passengerIds: [paid.passengers[0].id], reason: 'e2e' });
      check('cancel one seat: 90% of what was paid for it, fee kept', n(c1.data?.totalRefund) === n(Math.floor(paid.passengers[0].paidAmount * 90) / 100), j(c1.data));
      const c2 = await post(`/api/admin/bus/bookings/${paid.id}/cancel`, sa, { refundPercent: 100, reason: 'e2e' });
      check('Admin cancels the rest at 100%', c2.status === 200 && n(c2.data?.totalRefund) === n(paid.passengers[1].paidAmount + 23.6), j(c2.data));
      check('refunds never exceed what was paid', n((await get(`/api/bus/bookings/${paid.id}`, T.customer2)).data.refundedAmount) < n(paid.totalAmount));
      check('Admin cancelled the last seat: the offer can be used again', n((await book(tFar, 1, T.customer2)).quote?.birthdayDiscount) > 0);
    } finally {
      for (const k of ['bus.birthday.enabled', 'bus.birthday.max_discount', 'bus.birthday.budget_used']) await setS(k, bdayBefore[k]);
      await fixDob(me2.dateOfBirth, sa);
    }

    log('\n14. Fee report (Super Admin)');
    const fr = await get('/api/admin/bus/fee-report', sa);
    check('fee report opens for Super Admin', fr.status === 200, j(fr.data));
    check('fee report closed to City Admin', (await get('/api/admin/bus/fee-report', T.cityAdmin)).status === 403);
  } finally {
    for (const r of pausedRules) await put(`/api/operator/pricing-rules/${r.id}`, op, { ...r, active: true });
    const active = ((await get('/api/operator/pricing-rules', op)).data ?? []).filter((r) => r.active).map((r) => r.id);
    check('price rules are active again', pausedRules.every((r) => active.includes(r.id)));
    for (const k of feeKeys) if (before[k] !== undefined) await setS(k, before[k]);
    const after = Object.fromEntries(((await get('/api/admin/settings?category=BUS_FEES', sa)).data ?? []).map((s) => [s.key ?? s.settingKey, s.value ?? s.settingValue]));
    check('fee settings put back as they were', feeKeys.every((k) => String(after[k]) === String(before[k])), j(after));
  }

  log(`\n${passed} passed, ${failures.length} failed`);
  if (failures.length) { log('Failed:\n - ' + failures.join('\n - ')); process.exit(1); }
}

main().catch((e) => { console.error(e); process.exit(2); });
