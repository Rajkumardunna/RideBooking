/// Places shown on the "Route of stars" splash, chosen by the user's own state (owner's rule, 18-Dec-2026):
/// - The route ALWAYS starts at Pothavaram (the owner's home village), at the top of the map, in every state.
/// - The other five stops are well-known places of the state the phone is in, so someone in Gujarat sees
///   Ahmedabad, Surat... and someone in Telangana sees Hyderabad, Warangal...
/// - The state comes from the phone's last known location, read only when location permission was already
///   given (the splash never asks for it). Until a state is known: Vizag, Hyderabad, Delhi, Mumbai, Bengaluru, Kolkata, Chennai.
library;

import 'dart:math' as math;

const splashRouteStart = 'Pothavaram';

/// Shown after Pothavaram when the state is not known yet (first open, no location permission, outside India):
/// Vizag, Hyderabad, then the big cities across India (owner's choice, 18-Dec-2026). Seven places, 8 stops.
const neutralRoutePlaces = ['Vizag', 'Hyderabad', 'Delhi', 'Mumbai', 'Bengaluru', 'Kolkata', 'Chennai'];

/// State, its five route places, and points (lat, lng) inside it used to find the state from a location.
const statePlaces = <(String, List<String>, List<(double, double)>)>[
  (
    'Andhra Pradesh',
    ['Vijayawada', 'Vizag', 'Tirupati', 'Rajahmundry', 'Kurnool'],
    [
      (16.51, 80.65),
      (17.69, 83.22),
      (13.63, 79.42),
      (17.0, 81.8),
      (15.83, 78.04),
      (14.68, 77.6),
      (16.3, 80.44),
      (18.3, 83.9),
      (14.44, 79.99),
      (15.5, 80.05),
    ],
  ),
  (
    'Telangana',
    ['Hyderabad', 'Warangal', 'Karimnagar', 'Khammam', 'Nizamabad'],
    [
      (17.39, 78.49),
      (17.97, 79.59),
      (18.44, 79.13),
      (17.25, 80.15),
      (18.67, 78.09),
      (16.74, 78.0),
      (19.66, 78.53),
      (17.06, 79.27),
    ],
  ),
  (
    'Gujarat',
    ['Ahmedabad', 'Surat', 'Vadodara', 'Rajkot', 'Bhavnagar'],
    [(23.02, 72.57), (21.17, 72.83), (22.31, 73.18), (22.3, 70.8), (21.76, 72.15), (23.24, 69.67), (21.52, 70.46)],
  ),
  (
    'Maharashtra',
    ['Mumbai', 'Pune', 'Nagpur', 'Nashik', 'Aurangabad'],
    [
      (19.08, 72.88),
      (18.52, 73.86),
      (21.15, 79.09),
      (20.0, 73.79),
      (19.88, 75.34),
      (16.7, 74.24),
      (17.66, 75.91),
      (20.93, 77.75),
      (19.15, 77.31),
    ],
  ),
  (
    'Karnataka',
    ['Bengaluru', 'Mysuru', 'Hubballi', 'Mangaluru', 'Belagavi'],
    [
      (12.97, 77.59),
      (12.3, 76.64),
      (15.36, 75.12),
      (12.91, 74.86),
      (15.85, 74.5),
      (17.33, 76.83),
      (14.47, 75.92),
      (15.14, 76.92),
    ],
  ),
  (
    'Tamil Nadu',
    ['Chennai', 'Madurai', 'Coimbatore', 'Trichy', 'Salem'],
    [
      (13.08, 80.27),
      (9.93, 78.12),
      (11.02, 76.96),
      (10.79, 78.7),
      (11.66, 78.15),
      (8.71, 77.76),
      (12.92, 79.13),
      (8.09, 77.54),
    ],
  ),
  (
    'Kerala',
    ['Kochi', 'Thiruvananthapuram', 'Kozhikode', 'Thrissur', 'Kannur'],
    [(9.93, 76.27), (8.52, 76.94), (11.26, 75.78), (10.53, 76.21), (11.87, 75.37)],
  ),
  (
    'Goa',
    ['Panaji', 'Margao', 'Mapusa', 'Vasco', 'Ponda'],
    [(15.5, 73.83), (15.27, 73.96), (15.59, 73.81), (15.4, 73.81), (15.4, 74.01)],
  ),
  (
    'Odisha',
    ['Bhubaneswar', 'Cuttack', 'Puri', 'Rourkela', 'Sambalpur'],
    [
      (20.3, 85.82),
      (20.46, 85.88),
      (19.81, 85.83),
      (22.26, 84.85),
      (21.47, 83.97),
      (19.31, 84.79),
      (18.81, 82.71),
      (21.49, 86.93),
    ],
  ),
  (
    'West Bengal',
    ['Kolkata', 'Siliguri', 'Durgapur', 'Asansol', 'Howrah'],
    [(22.57, 88.36), (26.73, 88.4), (23.52, 87.31), (23.68, 86.98), (22.59, 88.31), (25.01, 88.14), (23.24, 87.86)],
  ),
  (
    'Bihar',
    ['Patna', 'Gaya', 'Muzaffarpur', 'Bhagalpur', 'Darbhanga'],
    [(25.59, 85.14), (24.8, 85.0), (26.12, 85.39), (25.24, 86.97), (26.15, 85.9), (25.78, 84.73), (25.78, 87.47)],
  ),
  (
    'Jharkhand',
    ['Ranchi', 'Jamshedpur', 'Dhanbad', 'Bokaro', 'Hazaribagh'],
    [(23.34, 85.31), (22.8, 86.2), (23.8, 86.43), (23.67, 86.15), (23.99, 85.36), (24.03, 84.07), (24.27, 87.25)],
  ),
  (
    'Chhattisgarh',
    ['Raipur', 'Bilaspur', 'Durg', 'Korba', 'Jagdalpur'],
    [(21.25, 81.63), (22.08, 82.15), (21.19, 81.28), (22.35, 82.68), (19.08, 82.02), (23.12, 83.2)],
  ),
  (
    'Madhya Pradesh',
    ['Bhopal', 'Indore', 'Jabalpur', 'Gwalior', 'Ujjain'],
    [
      (23.26, 77.41),
      (22.72, 75.86),
      (23.18, 79.99),
      (26.22, 78.18),
      (23.18, 75.78),
      (24.58, 80.83),
      (22.06, 78.94),
      (24.6, 77.73),
    ],
  ),
  (
    'Uttar Pradesh',
    ['Lucknow', 'Kanpur', 'Varanasi', 'Agra', 'Prayagraj'],
    [
      (26.85, 80.95),
      (26.45, 80.33),
      (25.32, 82.97),
      (27.18, 78.01),
      (25.44, 81.85),
      (28.98, 77.71),
      (28.37, 79.43),
      (26.76, 83.37),
      (25.45, 78.57),
    ],
  ),
  (
    'Rajasthan',
    ['Jaipur', 'Jodhpur', 'Udaipur', 'Kota', 'Ajmer'],
    [
      (26.91, 75.79),
      (26.24, 73.02),
      (24.59, 73.71),
      (25.21, 75.86),
      (26.45, 74.64),
      (28.02, 73.31),
      (26.92, 70.91),
      (27.56, 76.63),
    ],
  ),
  (
    'Punjab',
    ['Amritsar', 'Ludhiana', 'Jalandhar', 'Patiala', 'Bathinda'],
    [(31.63, 74.87), (30.9, 75.86), (31.33, 75.58), (30.34, 76.39), (30.21, 74.95)],
  ),
  (
    'Chandigarh',
    ['Chandigarh', 'Mohali', 'Panchkula', 'Zirakpur', 'Kharar'],
    [(30.73, 76.78), (30.7, 76.72), (30.69, 76.86), (30.64, 76.82), (30.75, 76.65)],
  ),
  (
    'Haryana',
    ['Gurugram', 'Faridabad', 'Panipat', 'Hisar', 'Karnal'],
    [(28.46, 77.03), (28.41, 77.32), (29.39, 76.97), (29.15, 75.72), (29.69, 76.99), (28.89, 76.61), (30.38, 76.78)],
  ),
  (
    'Delhi',
    ['Connaught Place', 'Dwarka', 'Rohini', 'Saket', 'Karol Bagh'],
    [(28.63, 77.22), (28.59, 77.05), (28.74, 77.07), (28.52, 77.21), (28.65, 77.19)],
  ),
  (
    'Himachal Pradesh',
    ['Shimla', 'Manali', 'Dharamshala', 'Mandi', 'Solan'],
    [(31.1, 77.17), (32.24, 77.19), (32.22, 76.32), (31.71, 76.93), (30.9, 77.1)],
  ),
  (
    'Uttarakhand',
    ['Dehradun', 'Haridwar', 'Rishikesh', 'Nainital', 'Haldwani'],
    [(30.32, 78.03), (29.95, 78.16), (30.09, 78.27), (29.38, 79.46), (29.22, 79.51), (30.73, 79.07)],
  ),
  (
    'Jammu and Kashmir',
    ['Srinagar', 'Jammu', 'Anantnag', 'Baramulla', 'Katra'],
    [(34.08, 74.8), (32.73, 74.86), (33.73, 75.15), (34.2, 74.34), (32.99, 74.93)],
  ),
  (
    'Ladakh',
    ['Leh', 'Kargil', 'Nubra', 'Pangong', 'Zanskar'],
    [(34.15, 77.58), (34.56, 76.13), (34.6, 77.55), (33.75, 78.65), (33.5, 76.9)],
  ),
  (
    'Assam',
    ['Guwahati', 'Dibrugarh', 'Silchar', 'Jorhat', 'Tezpur'],
    [(26.14, 91.74), (27.47, 94.91), (24.83, 92.78), (26.75, 94.2), (26.63, 92.8)],
  ),
  (
    'Meghalaya',
    ['Shillong', 'Tura', 'Jowai', 'Nongpoh', 'Cherrapunji'],
    [(25.58, 91.89), (25.51, 90.22), (25.45, 92.2), (25.9, 91.88), (25.27, 91.73)],
  ),
  (
    'Tripura',
    ['Agartala', 'Udaipur', 'Dharmanagar', 'Kailashahar', 'Belonia'],
    [(23.83, 91.28), (23.53, 91.48), (24.37, 92.16), (24.33, 92.0), (23.25, 91.45)],
  ),
  (
    'Manipur',
    ['Imphal', 'Thoubal', 'Bishnupur', 'Churachandpur', 'Ukhrul'],
    [(24.82, 93.94), (24.64, 94.01), (24.63, 93.76), (24.33, 93.68), (25.12, 94.36)],
  ),
  (
    'Mizoram',
    ['Aizawl', 'Lunglei', 'Champhai', 'Serchhip', 'Kolasib'],
    [(23.73, 92.72), (22.88, 92.73), (23.46, 93.33), (23.3, 92.85), (24.22, 92.68)],
  ),
  (
    'Nagaland',
    ['Kohima', 'Dimapur', 'Mokokchung', 'Wokha', 'Tuensang'],
    [(25.67, 94.11), (25.91, 93.73), (26.32, 94.51), (26.1, 94.27), (26.27, 94.82)],
  ),
  (
    'Arunachal Pradesh',
    ['Itanagar', 'Tawang', 'Pasighat', 'Ziro', 'Bomdila'],
    [(27.08, 93.61), (27.59, 91.87), (28.07, 95.33), (27.54, 93.83), (27.26, 92.42)],
  ),
  (
    'Sikkim',
    ['Gangtok', 'Namchi', 'Pelling', 'Mangan', 'Ravangla'],
    [(27.33, 88.61), (27.17, 88.36), (27.3, 88.24), (27.51, 88.53), (27.31, 88.36)],
  ),
  (
    'Puducherry',
    ['Puducherry', 'Auroville', 'Karaikal', 'Villianur', 'Ariyankuppam'],
    [(11.94, 79.81), (12.01, 79.81), (10.93, 79.84), (11.91, 79.76), (11.9, 79.82)],
  ),
];

String _norm(String s) => s.toLowerCase().replaceAll(RegExp(r'[^a-z]'), '');

const _aliases = {
  'orissa': 'Odisha',
  'pondicherry': 'Puducherry',
  'nctofdelhi': 'Delhi',
  'newdelhi': 'Delhi',
  'jammukashmir': 'Jammu and Kashmir',
};

/// The state as written in [statePlaces], from a state name in any spelling or case; null if unknown.
String? canonicalState(String? name) {
  if (name == null || name.trim().isEmpty) return null;
  final n = _norm(name);
  for (final s in statePlaces) {
    if (_norm(s.$1) == n) return s.$1;
  }
  return _aliases[n.replaceAll('and', '')] ?? _aliases[n];
}

/// The state a location is in (nearest known place within about 250 km), or null outside India / far from all.
String? stateNear(double lat, double lng) {
  String? best;
  var bestD = double.infinity;
  for (final s in statePlaces) {
    for (final p in s.$3) {
      final dy = p.$1 - lat, dx = (p.$2 - lng) * math.cos(lat * math.pi / 180);
      final d = dx * dx + dy * dy;
      if (d < bestD) {
        bestD = d;
        best = s.$1;
      }
    }
  }
  return bestD <= 2.25 * 2.25 ? best : null;
}

/// The route stops for [state]: Pothavaram first, then the state's five places (6 stops), or the default
/// seven when the state is not known (8 stops).
List<String> routePlacesFor(String? state) {
  final s = canonicalState(state);
  if (s == null) return [splashRouteStart, ...neutralRoutePlaces];
  final five = statePlaces.firstWhere((e) => e.$1 == s).$2;
  return [splashRouteStart, ...five.where((p) => p != splashRouteStart).take(5)];
}
