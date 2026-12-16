import { checkRoute, clockAfter, hoursMinutes, minutesAfterStart, parseLocation } from '../pages/FleetPages';

describe('new route helpers', () => {
  it('reads a location from numbers or a map link', () => {
    expect(parseLocation('17.3850, 78.4867')).toEqual({ lat: '17.3850', lng: '78.4867' });
    expect(parseLocation('https://www.google.com/maps/place/MGBS/@17.3784,78.4836,17z/data=x')).toEqual({ lat: '17.3784', lng: '78.4836' });
    expect(parseLocation('https://maps.google.com/?q=16.5062,80.6480')).toEqual({ lat: '16.5062', lng: '80.6480' });
    expect(parseLocation('https://www.google.com/maps/place/x/data=!3d17.44!4d78.50')).toEqual({ lat: '17.44', lng: '78.50' });
    expect(parseLocation('Ameerpet')).toBeNull();
    expect(parseLocation('99.1, 78.4')).toBeNull();
  });

  it('turns stop clock times into minutes after the start, past midnight too', () => {
    expect(minutesAfterStart('22:00', '22:00')).toBe(0);
    expect(minutesAfterStart('22:00', '23:30')).toBe(90);
    expect(minutesAfterStart('22:00', '05:15')).toBe(435);
    expect(minutesAfterStart('22:00', 'x')).toBeNull();
    expect(clockAfter('22:00', 150)).toBe('00:30 (next day)');
    expect(clockAfter('06:00', 90)).toBe('07:30');
    expect(hoursMinutes(435)).toBe('7 h 15 min');
  });

  it('still checks the route', () => {
    const stop = { name: 'MGBS', address: '', latitude: '', longitude: '', minutesFromStart: '0' };
    expect(checkRoute({ fromCityId: '1', toCityId: '2', distanceKm: '270', durationMinutes: '360',
      stops: [{ ...stop, stopType: 'BOARDING' }, { ...stop, name: 'Benz Circle', stopType: 'DROPPING', minutesFromStart: '360' }] })).toEqual([]);
    expect(checkRoute({ fromCityId: '1', toCityId: '2', distanceKm: '270', durationMinutes: '0', stops: [] })).toContain('Duration must be more than 0 minutes');
  });
});
