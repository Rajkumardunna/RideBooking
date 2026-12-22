import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/features/bus/bus_booking_screens.dart' show feeRows;

Future<void> _pump(WidgetTester tester, Map<String, dynamic> q) =>
    tester.pumpWidget(MaterialApp(home: Scaffold(body: Column(children: feeRows(q)))));

void main() {
  testWidgets('convenience fee and GST lines show only when the fee is on', (tester) async {
    await _pump(tester, {'convenienceFee': 30, 'feeGstPercent': 18, 'feeGstAmount': 5.4, 'feeLabel': 'Booking fee', 'gstLabel': 'GST'});
    expect(find.text('Booking fee'), findsOneWidget);
    expect(find.text('GST 18%'), findsOneWidget);

    await _pump(tester, {'convenienceFee': 15, 'feeGstAmount': 2.7, 'taxLines': [
      {'label': 'IGST 5% on ticket fare', 'amount': 24},
      {'label': 'CGST 9% on convenience fee', 'amount': 1.35},
      {'label': 'SGST 9% on convenience fee', 'amount': 1.35},
    ]});
    expect(find.text('IGST 5% on ticket fare'), findsOneWidget);
    expect(find.text('CGST 9% on convenience fee'), findsOneWidget);
    expect(find.text('₹1.35'), findsNWidgets(2));
    expect(find.text('GST 18%'), findsNothing);

    await _pump(tester, {'convenienceFee': 0, 'feeGstAmount': 0});
    expect(find.text('Convenience fee'), findsNothing);
    expect(find.textContaining('GST'), findsNothing);
  });
}
