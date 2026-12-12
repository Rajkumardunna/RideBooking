/// Daily journey quote shown under the RideBokking name on the splash and welcome screens.
///
/// - Bundled in the app (works offline, no external service).
/// - One quote per calendar day, the same all day, a different one the next day.
/// - Every quote is used once before any repeats (a fresh shuffled order for each round).
/// - The three languages are parallel lists, so changing the language shows the same quote translated.
/// - Two quotes are faith-inspired; people can turn those off in Profile → Settings.
library;

import 'dart:math';

/// Indexes (in the lists below) of the faith-inspired quotes.
const faithQuoteIndexes = <int>{2, 20};

const journeyQuotes = <String, List<String>>{
  'en': [
    'Every journey begins with trust.',
    'Every journey is a new blessing.',
    'May grace guide every road you travel.',
    'Travel safely, arrive happily.',
    'Every destination begins with a journey.',
    'Trust the journey and cherish every moment.',
    'May every road lead you safely home.',
    'The best journeys are shared with care.',
    'Go gently. Someone is waiting for you.',
    'Every mile brings you closer to the people you love.',
    'Safe roads, kind hearts, happy arrivals.',
    'A good journey starts with a calm heart.',
    'Travel light, travel safe, travel happy.',
    'Every ride is a story waiting to be told.',
    'May your path be smooth and your return joyful.',
    'Arrive with a smile. The road remembers kindness.',
    'Wherever you go, go with peace.',
    'Small journeys, big blessings.',
    'Home is where every good journey ends.',
    'Patience on the road is the shortest way home.',
    "May God's blessings travel with you.",
    'Begin with hope, travel with care, arrive with joy.',
    'Every sunrise is an invitation to a new journey.',
    'Kind fellow travellers make every road lighter.',
    'The road may be long, but you are never alone.',
    'Let every journey bring you peace.',
    'Journeys end, memories travel on.',
    "Today's road leads to tomorrow's smiles.",
  ],
  'te': [
    'ప్రతి ప్రయాణం నమ్మకంతో మొదలవుతుంది.',
    'ప్రతి ప్రయాణం ఒక కొత్త ఆశీర్వాదం.',
    'మీరు వెళ్లే ప్రతి దారిలో దైవ కృప తోడుండాలి.',
    'సురక్షితంగా ప్రయాణించండి, సంతోషంగా చేరుకోండి.',
    'ప్రతి గమ్యం ఒక ప్రయాణంతోనే మొదలవుతుంది.',
    'ప్రయాణాన్ని నమ్మండి, ప్రతి క్షణాన్ని ఆస్వాదించండి.',
    'ప్రతి దారి మిమ్మల్ని క్షేమంగా ఇంటికి చేర్చాలి.',
    'శ్రద్ధగా పంచుకున్న ప్రయాణాలే అత్యుత్తమమైనవి.',
    'నెమ్మదిగా వెళ్లండి. మీ కోసం ఎవరో ఎదురుచూస్తున్నారు.',
    'ప్రతి మైలు మిమ్మల్ని మీ ప్రియమైనవారికి దగ్గర చేస్తుంది.',
    'సురక్షిత దారులు, మంచి మనసులు, సంతోషకర గమ్యాలు.',
    'మంచి ప్రయాణం ప్రశాంతమైన మనసుతో మొదలవుతుంది.',
    'తేలికగా, సురక్షితంగా, సంతోషంగా ప్రయాణించండి.',
    'ప్రతి ప్రయాణం చెప్పాల్సిన ఒక కథ.',
    'మీ దారి సాఫీగా, మీ తిరుగు ప్రయాణం ఆనందంగా ఉండాలి.',
    'చిరునవ్వుతో చేరుకోండి. దారి మంచితనాన్ని గుర్తుంచుకుంటుంది.',
    'ఎక్కడికి వెళ్లినా ప్రశాంతంగా వెళ్లండి.',
    'చిన్న ప్రయాణాలు, పెద్ద ఆశీస్సులు.',
    'ప్రతి మంచి ప్రయాణం ముగిసే చోటే ఇల్లు.',
    'దారిలో ఓర్పే ఇంటికి దగ్గరి దారి.',
    'దేవుని ఆశీస్సులు మీ ప్రయాణంలో తోడుండాలి.',
    'ఆశతో మొదలుపెట్టండి, జాగ్రత్తగా ప్రయాణించండి, ఆనందంగా చేరుకోండి.',
    'ప్రతి సూర్యోదయం ఒక కొత్త ప్రయాణానికి ఆహ్వానం.',
    'మంచి సహప్రయాణికులు ప్రతి దారిని తేలిక చేస్తారు.',
    'దారి పొడవైనా, మీరు ఎప్పుడూ ఒంటరి కాదు.',
    'ప్రతి ప్రయాణం మీకు ప్రశాంతతను ఇవ్వాలి.',
    'ప్రయాణాలు ముగుస్తాయి, జ్ఞాపకాలు కొనసాగుతాయి.',
    'ఈ రోజు దారి రేపటి చిరునవ్వులకు దారి.',
  ],
  'hi': [
    'हर सफ़र भरोसे से शुरू होता है।',
    'हर सफ़र एक नया आशीर्वाद है।',
    'आपकी हर राह पर ईश्वर की कृपा बनी रहे।',
    'सुरक्षित चलें, खुशी से पहुँचें।',
    'हर मंज़िल एक सफ़र से शुरू होती है।',
    'सफ़र पर भरोसा रखें, हर पल को संजोएँ।',
    'हर राह आपको सकुशल घर पहुँचाए।',
    'परवाह से बाँटे गए सफ़र सबसे अच्छे होते हैं।',
    'आराम से चलें। कोई आपका इंतज़ार कर रहा है।',
    'हर मील आपको अपनों के और क़रीब लाता है।',
    'सुरक्षित राहें, नेक दिल, खुशहाल मंज़िलें।',
    'अच्छा सफ़र शांत मन से शुरू होता है।',
    'हल्के चलें, सुरक्षित चलें, खुश रहें।',
    'हर सवारी एक कहानी है।',
    'आपकी राह आसान हो और वापसी खुशियों भरी।',
    'मुस्कान के साथ पहुँचें। राह नेकी याद रखती है।',
    'जहाँ भी जाएँ, शांति के साथ जाएँ।',
    'छोटे सफ़र, बड़े आशीर्वाद।',
    'घर वहीं है जहाँ हर अच्छा सफ़र पूरा होता है।',
    'राह में धैर्य ही घर का सबसे छोटा रास्ता है।',
    'भगवान का आशीर्वाद आपके सफ़र में साथ रहे।',
    'उम्मीद से शुरू करें, सावधानी से चलें, खुशी से पहुँचें।',
    'हर सूर्योदय एक नए सफ़र का न्योता है।',
    'अच्छे हमसफ़र हर राह को आसान बना देते हैं।',
    'राह लंबी हो, पर आप कभी अकेले नहीं हैं।',
    'हर सफ़र आपको सुकून दे।',
    'सफ़र ख़त्म होते हैं, यादें साथ चलती हैं।',
    'आज की राह कल की मुस्कानों तक जाती है।',
  ],
};

/// Days since 1 Jan 2020 for the phone's local calendar date (time of day ignored).
int dayNumber(DateTime now) => DateTime.utc(now.year, now.month, now.day).difference(DateTime.utc(2020)).inDays;

/// The order of quotes for one round: a shuffle seeded by the round number, so every phone shows the
/// same quote on the same day, and no quote repeats until the round is over.
List<int> roundOrder(int round, List<int> pool) {
  final order = [...pool]..shuffle(Random(round * 7919 + 17));
  return order;
}

/// Index (into the lists above) of today's quote.
int quoteIndexFor(DateTime now, {bool includeFaith = true}) {
  final count = journeyQuotes['en']!.length;
  final pool = [for (var i = 0; i < count; i++) if (includeFaith || !faithQuoteIndexes.contains(i)) i];
  final day = dayNumber(now);
  final round = day ~/ pool.length;
  final order = roundOrder(round, pool);
  var pick = order[day % pool.length];
  // Avoid showing the same quote two days running across the end of a round.
  if (day % pool.length == 0 && round > 0) {
    final previous = roundOrder(round - 1, pool).last;
    if (pick == previous) pick = order[1];
  } else if (day % pool.length == 1 && round > 0) {
    final previous = roundOrder(round - 1, pool).last;
    if (order[0] == previous) pick = order[0];
  }
  return pick;
}

/// Today's quote in [lang] (falls back to English for a language without quotes).
String quoteFor(DateTime now, String lang, {bool includeFaith = true}) {
  final list = journeyQuotes[lang] ?? journeyQuotes['en']!;
  return list[quoteIndexFor(now, includeFaith: includeFaith)];
}
