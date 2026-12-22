import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../core/app_state.dart';
import '../core/format.dart';
import '../core/l10n.dart';
import 'theme.dart';

/// Date of birth on sign-up and in the profile. Asked, optional, required or locked, and the line under it, come from
/// the server (Admin > System Configuration, category BIRTHDAY).
class DateOfBirthField extends StatelessWidget {
  const DateOfBirthField({super.key, required this.value, required this.onChanged, this.locked = false, this.required = false});
  final DateTime? value;
  final ValueChanged<DateTime> onChanged;
  final bool locked;
  final bool required;

  @override
  Widget build(BuildContext context) {
    final rules = context.watch<AppState>().config.dateOfBirth;
    final note = locked ? rules.lockedNote : rules.note;
    return FormField<DateTime>(
      validator: (_) => required && value == null ? context.tr('validation_dob') : null,
      builder: (field) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        InkWell(
          onTap: locked
              ? null
              : () async {
                  final now = DateTime.now();
                  final d = await showDatePicker(
                    context: context,
                    initialDate: value ?? DateTime(now.year - 25, now.month, 1),
                    firstDate: DateTime(now.year - 120, now.month, now.day),
                    lastDate: DateTime(now.year, now.month, now.day - 1),
                    // Years first: scrolling back month by month to a birth year takes too long.
                    initialDatePickerMode: DatePickerMode.year,
                    helpText: context.tr('date_of_birth'),
                  );
                  if (d != null) onChanged(d);
                },
          child: InputDecorator(
            decoration: InputDecoration(
              labelText: context.tr(required || locked ? 'date_of_birth' : 'date_of_birth_optional'),
              prefixIcon: const Icon(Icons.cake_outlined),
              suffixIcon: locked ? const Icon(Icons.lock_outline_rounded) : null,
              errorText: field.errorText,
            ),
            child: Text(value == null ? context.tr('tap_to_choose') : Fmt.date(value)),
          ),
        ),
        if (note != null)
          Padding(
            padding: const EdgeInsets.only(top: RbSpace.xs, left: 4),
            child: Text(note, style: Theme.of(context).textTheme.bodySmall),
          ),
      ]),
    );
  }
}
