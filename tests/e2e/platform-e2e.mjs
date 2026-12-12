// End-to-end check of the whole platform against a running TESTING backend (real API, real database).
//
//   node tests/e2e/platform-e2e.mjs [http://localhost:8080]
//
// It signs in with the testing accounts from the README, so it refuses to run unless the backend says
// environment = TESTING. It adds clearly named "E2E" records (a bus, a route, trips, bookings, a ride,
// a FriendlyRide trip) and cancels what it can at the end. It never deletes anything.
// Payments go through the sandbox only.

const BASE = (process.argv[2] || 'http://localhost:8080').replace(/\/$/, '');
const PASSWORD = process.env.RB_TEST_ACCOUNT_PASSWORD || 'Test@12345'; // README testing password (testing database only)
const A = {
  superAdmin: '9000000001', cityAdmin: '9000000002', supportAdmin: '9000000003',
  operator: '9000000010', operatorBoarding: '9000000011', customer: '9000000020', customer2: '9000000021',
  driverBike: '9000000030', driverCarpool: '9000000033',
};

let passed = 0;
const failures = [];
const log = (s) => console.log(s);
function check(name, ok, detail = '') {
  if (ok) { passed++; log(`  ok   ${name}`); } else { failures.push(name); log(`  FAIL ${name} ${detail}`); }
}
async function call(method, path, token, body, headers = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}), ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { status: res.status, data };
}
const get = (p, t) => call('GET', p, t);
const post = (p, t, b, h) => call('POST', p, t, b ?? {}, h);
const put = (p, t, b) => call('PUT', p, t, b);
async function login(phone) {
  const r = await post('/api/auth/login', null, { phone, password: PASSWORD, device: { deviceId: 'e2e-script', deviceName: 'E2E script', platform: 'WEB' } });
  if (r.status !== 200) throw new Error(`login ${phone} -> ${r.status} ${JSON.stringify(r.data)}`);
  return { token: r.data.accessToken, user: r.data.user };
}
const istDate = (d) => new Date(d.getTime() + 5.5 * 3600e3).toISOString().slice(0, 10);
const uniq = Date.now().toString(36).slice(-5).toUpperCase();

async function main() {
  const cfg = await get('/api/public/app-config');
  if (cfg.status !== 200 || cfg.data.environment !== 'TESTING') throw new Error('Refusing: backend is not the TESTING environment');
  log(`Backend ${BASE} (TESTING), run ${uniq}`);

  // ------------------------------------------------------------------ 1. roles and permissions
  log('\n1. Roles: each account gets its own role and only its own powers');
  const S = {};
  for (const [k, phone] of Object.entries(A)) S[k] = await login(phone);
  const roles = (k) => S[k].user.roles ?? [];
  check('Super Admin has SUPER_ADMIN', roles('superAdmin').includes('SUPER_ADMIN'));
  check('City Admin has CITY_ADMIN', roles('cityAdmin').includes('CITY_ADMIN'));
  check('Support Admin has SUPPORT_ADMIN', roles('supportAdmin').includes('SUPPORT_ADMIN'));
  check('Operator has OPERATOR', roles('operator').includes('OPERATOR'));
  check('Driver has DRIVER', roles('driverBike').includes('DRIVER'));
  check('Customer has only customer powers', roles('customer').every((r) => r === 'CUSTOMER'), JSON.stringify(roles('customer')));

  const matrix = [
    // [who, method, path, expected status]
    ['customer', 'GET', '/api/admin/dashboard/summary', 403], ['customer', 'GET', '/api/operator/me', 403],
    ['customer', 'GET', '/api/admin/localride/fares', 403],
    ['driverBike', 'GET', '/api/admin/dashboard/summary', 403], ['driverBike', 'GET', '/api/operator/me', 403],
    ['driverBike', 'GET', '/api/driver/profile', 200],
    ['operator', 'GET', '/api/operator/me', 200], ['operator', 'GET', '/api/admin/dashboard/summary', 403],
    ['cityAdmin', 'GET', '/api/admin/dashboard/summary', 200], ['cityAdmin', 'GET', '/api/admin/localride/fares', 200],
    ['cityAdmin', 'GET', '/api/operator/me', 403], ['cityAdmin', 'GET', '/api/admin/audit-logs', 403],
    ['supportAdmin', 'GET', '/api/admin/audit-logs', 200], ['supportAdmin', 'GET', '/api/admin/bus/routes', 403],
    ['superAdmin', 'GET', '/api/admin/audit-logs', 200], ['superAdmin', 'GET', '/api/admin/settings', 200],
  ];
  for (const [who, m, p, want] of matrix) {
    const r = await call(m, p, S[who].token);
    check(`${who} ${m} ${p} -> ${want}`, r.status === want, `(got ${r.status})`);
  }
  // Any customer may apply to drive (onboarding), but cannot act as a driver until registered and approved.
  const notDriver = await post('/api/driver/online', S.customer.token, { online: true, lat: 17.4, lng: 78.4 });
  check('customer cannot go online as a driver', notDriver.status === 400 && notDriver.data?.code === 'NOT_A_DRIVER', JSON.stringify(notDriver.data));
  check('Guest cannot open admin APIs', (await get('/api/admin/dashboard/summary')).status === 401);
  check('Only Super Admin changes settings',
    (await put('/api/admin/settings/app.default_theme', S.cityAdmin.token, { value: 'SYSTEM', reason: 'e2e' })).status === 403);

  // ------------------------------------------------------------------ 2. BookTheBus setup by the operator
  log('\n2. BookTheBus: operator sets up bus, route, trip and fare');
  const op = S.operator.token;
  const cities = (await get('/api/public/cities')).data;
  const hyd = cities.find((c) => c.name === 'Hyderabad'), vja = cities.find((c) => c.name === 'Vijayawada');
  const layouts = (await get('/api/operator/layouts', op)).data;
  check('operator has seat layouts', Array.isArray(layouts) && layouts.length > 0);
  const layout = layouts[0].layout ?? layouts[0];
  const reg = `TS09E2E${uniq.slice(-4)}`;
  const bus = await post('/api/operator/buses', op, { registrationNumber: reg, name: `E2E Express ${uniq}`, ac: true, seatType: 'SLEEPER',
    layoutId: layout.id, amenities: ['WIFI', 'CHARGING'], gpsEnabled: true, active: true });
  check('add bus (type, registration, layout)', bus.status === 200, JSON.stringify(bus.data));
  const busEdit = await put(`/api/operator/buses/${bus.data.id}`, op, { registrationNumber: reg, name: `E2E Express ${uniq} (edited)`, ac: true,
    seatType: 'SLEEPER', layoutId: layout.id, amenities: ['WIFI', 'CHARGING', 'WATER'], gpsEnabled: true, active: true });
  check('edit bus', busEdit.status === 200 && String(busEdit.data.name).includes('edited'), JSON.stringify(busEdit.data));
  const route = await post('/api/operator/routes', op, { fromCityId: hyd.id, toCityId: vja.id, distanceKm: 275, durationMinutes: 330, stops: [
    { cityId: hyd.id, name: `E2E Kukatpally ${uniq}`, address: 'KPHB bus stop', latitude: 17.4948, longitude: 78.3996, stopType: 'BOARDING', minutesFromStart: 0 },
    { cityId: hyd.id, name: `E2E LB Nagar ${uniq}`, address: 'LB Nagar circle', latitude: 17.3457, longitude: 78.5522, stopType: 'BOARDING', minutesFromStart: 45 },
    { cityId: vja.id, name: `E2E Benz Circle ${uniq}`, address: 'Benz Circle', latitude: 16.4991, longitude: 80.6563, stopType: 'DROPPING', minutesFromStart: 320 },
    { cityId: vja.id, name: `E2E PNBS ${uniq}`, address: 'Pandit Nehru Bus Station', latitude: 16.5094, longitude: 80.6181, stopType: 'DROPPING', minutesFromStart: 330 },
  ] });
  check('create route with boarding and dropping points', route.status === 200, JSON.stringify(route.data));
  const routeId = route.data.route?.id ?? route.data.id;
  const dep = new Date(Date.now() + 4 * 86400e3);
  dep.setUTCHours(16, 0, 0, 0); // 21:30 IST
  const trip = await post('/api/operator/trips', op, { routeId, busId: bus.data.id, departureAt: dep.toISOString(), baseFare: 799 });
  check('create trip with date, time and fare', trip.status === 200 && trip.data.published === true, JSON.stringify(trip.data));
  const tripId = trip.data.id;
  const fare = await put(`/api/operator/trips/${tripId}`, op, { baseFare: 849, reason: 'e2e fare change' });
  check('change fare', fare.status === 200 && Number(fare.data.baseFare) === 849);
  check('arrival time follows route duration', new Date(trip.data.arrivalAt) - new Date(trip.data.departureAt) === 330 * 60e3);
  check('boarding staff cannot create trips',
    (await post('/api/operator/trips', S.operatorBoarding.token, { routeId, busId: bus.data.id, departureAt: dep.toISOString(), baseFare: 1 })).status === 403);

  // publish / unpublish and customer visibility
  const search = { fromCityId: hyd.id, toCityId: vja.id, date: istDate(dep) };
  const found = async () => ((await post('/api/public/bus/search', null, search)).data ?? []).find((t) => t.tripId === tripId);
  check('published trip appears in customer search', !!(await found()));
  check('customer sees the new fare', Number((await found())?.fromPrice) >= 849, JSON.stringify(await found()));
  await post(`/api/operator/trips/${tripId}/publish`, op, { published: false, reason: 'e2e' });
  check('unpublished trip disappears from search', !(await found()));
  check('unpublished trip cannot be opened', (await get(`/api/public/bus/trips/${tripId}`)).status === 404);
  await post(`/api/operator/trips/${tripId}/publish`, op, { published: true, reason: 'e2e' });
  check('re-published trip is back', !!(await found()));
  const detail = await get(`/api/public/bus/trips/${tripId}`);
  check('trip detail shows boarding and dropping points', detail.data?.boardingPoints?.length === 2 && detail.data?.droppingPoints?.length === 2);

  // ------------------------------------------------------------------ 3. customer booking and dashboards
  log('\n3. Customer search, seats, booking, sandbox payment, dashboards');
  const cu = S.customer.token;
  const seats = (await get(`/api/public/bus/trips/${tripId}/seats`)).data;
  const free = seats.filter((s) => s.status === 'AVAILABLE' && !s.ladiesOnly).slice(0, 2).map((s) => s.seatNumber);
  check('guest can see the seat map', free.length === 2);
  const lockGuest = await post(`/api/bus/trips/${tripId}/lock`, null, { seats: free });
  check('guest must sign in to hold seats', lockGuest.status === 401);
  const lock = await post(`/api/bus/trips/${tripId}/lock`, cu, { seats: free });
  check('customer holds seats', lock.status === 200, JSON.stringify(lock.data));
  const seatsAfterLock = (await get(`/api/public/bus/trips/${tripId}/seats`)).data;
  check('held seats show as unavailable to others', free.every((n) => seatsAfterLock.find((s) => s.seatNumber === n)?.status !== 'AVAILABLE'));
  const bk = await post('/api/bus/bookings', cu, { tripId, boardingPointId: detail.data.boardingPoints[0].id, droppingPointId: detail.data.droppingPoints[1].id,
    passengers: [{ seatNumber: free[0], name: 'E2E Rider One', age: 33, gender: 'MALE' }, { seatNumber: free[1], name: 'E2E Rider Two', age: 30, gender: 'FEMALE' }] });
  check('create booking', bk.status === 200, JSON.stringify(bk.data));
  const pay = await post(`/api/bus/bookings/${bk.data.id}/pay`, cu, { method: 'UPI' }, { 'Idempotency-Key': `e2e-${uniq}` });
  check('start payment (sandbox)', pay.status === 200 && !!pay.data.paymentRef, JSON.stringify(pay.data));
  const done = await post(`/api/payments/${pay.data.paymentRef}/sandbox/complete`, cu, { success: true });
  check('sandbox payment succeeds', done.status === 200, JSON.stringify(done.data));
  const mine = await get(`/api/bus/bookings/${bk.data.id}`, cu);
  check('booking is confirmed for the customer', mine.data?.status === 'CONFIRMED' || mine.data?.booking?.status === 'CONFIRMED', JSON.stringify(mine.data).slice(0, 200));
  const seatsAfter = (await get(`/api/public/bus/trips/${tripId}/seats`)).data;
  check('booked seats show as booked', free.every((n) => seatsAfter.find((s) => s.seatNumber === n)?.status === 'BOOKED'));
  const ref = mine.data?.bookingRef ?? mine.data?.booking?.bookingRef;
  const opBookings = await get('/api/operator/bookings', op);
  check('operator booking dashboard shows it', JSON.stringify(opBookings.data).includes(ref));
  const pax = await get(`/api/operator/trips/${tripId}/passengers`, op);
  check('operator passenger list shows both passengers', JSON.stringify(pax.data).includes('E2E Rider One') && JSON.stringify(pax.data).includes('E2E Rider Two'));
  const adminBookings = await get(`/api/admin/bus/bookings?q=${ref}`, S.superAdmin.token);
  check('admin booking dashboard shows it', JSON.stringify(adminBookings.data).includes(ref));
  const other = await get(`/api/bus/bookings/${bk.data.id}`, S.customer2.token);
  check('another customer cannot see the booking', other.status === 404 || other.status === 403, `(got ${other.status})`);

  // ------------------------------------------------------------------ 4. LocalRide
  log('\n4. LocalRide: fares, service hours, estimate, booking, driver');
  const ca = S.cityAdmin.token;
  const fares = (await get('/api/admin/localride/fares', ca)).data;
  const bike = fares.find((f) => f.cityId === hyd.id && f.vehicleType === 'BIKE');
  check('City Admin sees Hyderabad fares (Bike, Auto, Cab)', ['BIKE', 'AUTO', 'CAB'].every((v) => fares.some((f) => f.cityId === hyd.id && f.vehicleType === v)));
  // Clear an old active ride from a previous run, if any.
  for (const r of ((await get('/api/localride/rides', cu)).data?.content ?? (await get('/api/localride/rides', cu)).data ?? [])) {
    const st = r.status ?? r.ride?.status, id = r.id ?? r.ride?.id;
    if (['SEARCHING', 'ACCEPTED', 'ARRIVED'].includes(st)) await post(`/api/localride/rides/${id}/cancel`, cu, { reason: 'e2e cleanup' });
  }
  const fareBody = { cityId: hyd.id, vehicleType: 'BIKE', baseFare: bike.baseFare, perKm: bike.perKm, perMinute: bike.perMinute, minimumFare: bike.minimumFare, reason: 'e2e' };
  const nowIst = new Date(Date.now() + 5.5 * 3600e3);
  const hhmm = (h) => `${String((nowIst.getUTCHours() + h + 24) % 24).padStart(2, '0')}:00`;
  const closed = await put('/api/admin/localride/fares', ca, { ...fareBody, serviceStart: hhmm(3), serviceEnd: hhmm(5) });
  check('City Admin sets Bike service hours', closed.status === 200 && !!closed.data.serviceStart, JSON.stringify(closed.data));
  const pick = { pickupLat: 17.4375, pickupLng: 78.4482, dropLat: 17.4156, dropLng: 78.4747 }; // Ameerpet -> Lakdikapul
  let est = await post('/api/public/localride/estimate', null, pick);
  check('outside hours, Bike shows as not running', est.data?.options?.find((o) => o.vehicleType === 'BIKE')?.open === false);
  check('outside hours, Bike cannot be booked', (await post('/api/localride/rides', cu, { vehicleType: 'BIKE', ...pick, paymentMethod: 'CASH' })).data?.code === 'OUTSIDE_SERVICE_HOURS');
  await put('/api/admin/localride/fares', ca, { ...fareBody, allDay: true });
  est = await post('/api/public/localride/estimate', null, pick);
  const bikeOpt = est.data?.options?.find((o) => o.vehicleType === 'BIKE');
  check('guest gets fare estimates for Bike, Auto, Cab', est.status === 200 && est.data.options.length >= 3, JSON.stringify(est.data).slice(0, 200));
  const expectMin = Number(bike.minimumFare);
  check('fare is at least the minimum fare', Number(bikeOpt.fare.total) >= expectMin, `${bikeOpt.fare.total} vs ${expectMin}`);
  check('City Admin cannot change another city', (await put('/api/admin/localride/fares', ca, { ...fareBody, cityId: vja.id })).status === 403);

  const dr = S.driverBike.token;
  const online = await post('/api/driver/online', dr, { online: true, lat: 17.4380, lng: 78.4485 });
  check('Bike driver goes online near the pickup', online.status === 200, JSON.stringify(online.data).slice(0, 200));
  const est2 = await post('/api/localride/estimate', cu, pick);
  check('signed-in estimate shows the driver nearby', (est2.data?.options?.find((o) => o.vehicleType === 'BIKE')?.availableDrivers ?? 0) >= 1, JSON.stringify(est2.data?.options));
  const ride = await post('/api/localride/rides', cu, { vehicleType: 'BIKE', ...pick, pickupAddress: 'Ameerpet', dropAddress: 'Lakdikapul', paymentMethod: 'CASH' });
  check('customer books a Bike ride', ride.status === 200, JSON.stringify(ride.data).slice(0, 300));
  const rideId = ride.data?.ride?.id ?? ride.data?.id;
  const offer = await get('/api/driver/localride/offer', dr);
  const offerId = offer.data?.offerId;
  check('driver receives the ride offer', !!offerId, JSON.stringify(offer.data).slice(0, 200));
  if (offerId) {
    const acc = await post(`/api/driver/localride/offers/${offerId}/accept`, dr);
    check('driver accepts', acc.status === 200, JSON.stringify(acc.data).slice(0, 200));
    const view = await get(`/api/localride/rides/${rideId}`, cu);
    check('customer sees the driver assigned', JSON.stringify(view.data).includes('ACCEPTED'));
    const adminRides = await get('/api/admin/localride/rides', ca);
    check('City Admin ride monitor shows it', JSON.stringify(adminRides.data).includes(`"id":${rideId}`));
    const cancel = await post(`/api/localride/rides/${rideId}/cancel`, cu, { reason: 'e2e test ride' });
    check('customer can cancel the test ride', cancel.status === 200);
  }
  await post('/api/driver/online', dr, { online: false });

  // ------------------------------------------------------------------ 5. FriendlyRide
  log('\n5. FriendlyRide: driver publishes, customer finds and books, seats update');
  const dc = S.driverCarpool.token;
  const prof = (await get('/api/driver/profile', dc)).data;
  const car = (prof?.vehicles ?? []).find((v) => v.vehicleType === 'CAR' || v.vehicleType === 'CAB') ?? prof?.vehicles?.[0];
  check('carpool driver has a vehicle', !!car, JSON.stringify(prof?.vehicles));
  const frDep = new Date(Date.now() + 3 * 86400e3);
  frDep.setUTCHours(2, 30, 0, 0); // 08:00 IST
  const fr = await post('/api/driver/friendlyride/trips', dc, { vehicleId: car.id, fromCityId: hyd.id, toCityId: vja.id, fromText: `E2E Ameerpet ${uniq}`,
    toText: 'Benz Circle', departureAt: frDep.toISOString(), seats: 3, seatPrice: 500, notes: 'E2E test ride' });
  check('driver publishes a ride (from, to, date, seats, price)', fr.status === 200, JSON.stringify(fr.data).slice(0, 300));
  const frId = fr.data?.trip?.id ?? fr.data?.id;
  const frFind = async () => ((await get(`/api/public/friendlyride/search?fromCityId=${hyd.id}&toCityId=${vja.id}&date=${istDate(frDep)}&seats=1`)).data ?? [])
    .find((t) => (t.trip?.id ?? t.id) === frId);
  const listed = await frFind();
  check('ride appears in guest search', !!listed);
  check('search shows 3 seats free', listed?.trip?.availableSeats === 3, JSON.stringify(listed).slice(0, 300));
  const req = await post(`/api/friendlyride/trips/${frId}/requests`, cu, { seats: 2, pricePerSeat: 500 });
  check('customer requests 2 seats', req.status === 200, JSON.stringify(req.data).slice(0, 200));
  const reqId = req.data?.request?.id ?? req.data?.id;
  const acc = await post(`/api/driver/friendlyride/requests/${reqId}/accept`, dc);
  check('driver accepts the request', acc.status === 200, JSON.stringify(acc.data).slice(0, 200));
  const after = await frFind();
  check('seats free drop to 1 after booking', after?.trip?.availableSeats === 1, JSON.stringify(after).slice(0, 300));
  const tooMany = await post(`/api/friendlyride/trips/${frId}/requests`, S.customer2.token, { seats: 2, pricePerSeat: 500 });
  check('cannot request more seats than are left', tooMany.status >= 400, `(got ${tooMany.status})`);
  const adminFr = await get('/api/admin/friendlyride/trips', S.superAdmin.token);
  check('admin sees the FriendlyRide trip', JSON.stringify(adminFr.data).includes(`E2E Ameerpet ${uniq}`));
  await post(`/api/driver/friendlyride/trips/${frId}/cancel`, dc, { reason: 'e2e test ride' });

  // ------------------------------------------------------------------ 6. clean up the bus test data (cancel, never delete)
  log('\n6. Clean up: cancel the E2E bus booking and trip');
  const cb = await post(`/api/bus/bookings/${bk.data.id}/cancel`, cu, { reason: 'e2e cleanup' });
  check('customer cancels the test booking (sandbox refund)', cb.status === 200);
  const ct = await post(`/api/operator/trips/${tripId}/cancel`, op, { reason: 'e2e cleanup' });
  check('operator cancels the test trip', ct.status === 200);
  check('cancelled trip is gone from search', !(await found()));

  log(`\n${passed} passed, ${failures.length} failed`);
  if (failures.length) { log('Failed: ' + failures.join(' | ')); process.exit(1); }
}

main().catch((e) => { console.error('ERROR', e.message); process.exit(2); });
