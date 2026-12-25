import 'dart:io';

import 'package:flutter/material.dart';

import 'package:flutter/services.dart';
import 'package:permission_handler/permission_handler.dart';

/// Starts an explicitly consented Android MediaProjection session. Frames are
/// captured only from the persistent notification and handed to the share UI.
class ScreenGuideScreen extends StatefulWidget {
  const ScreenGuideScreen({super.key});

  @override
  State<ScreenGuideScreen> createState() => _ScreenGuideScreenState();
}

class _ScreenGuideScreenState extends State<ScreenGuideScreen> {
  static const _channel = MethodChannel('com.privateagent/accessibility');
  bool _starting = false;
  String? _status;

  Future<void> _start() async {
    if (_starting) return;
    setState(() { _starting = true; _status = null; });
    try {
      if (Platform.isAndroid) {
        final notificationPermission = await Permission.notification.request();
        if (!notificationPermission.isGranted) {
          if (mounted) {
            setState(() => _status = 'Разреши уведомления AbuZar: через них доступны кнопки «Снимок» и «Остановить».');
          }
          return;
        }
      }
      final started = await _channel.invokeMethod<bool>('requestProjection') ?? false;
      if (!mounted) return;
      setState(() => _status = started
          ? 'Запись экрана разрешена. Перейди в нужное приложение. Чтобы передать снимок мне, нажми «Снимок» в постоянном уведомлении и выбери ChatGPT.'
          : 'Доступ к записи экрана не предоставлен.');
    } on PlatformException catch (e) {
      if (mounted) setState(() => _status = e.message ?? 'Не удалось начать запись экрана.');
    } finally {
      if (mounted) setState(() => _starting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Помощь по экрану')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        Card(child: Padding(padding: const EdgeInsets.all(16), child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Row(children: [Icon(Icons.privacy_tip_outlined), SizedBox(width: 10), Expanded(child: Text('Только по твоей команде', style: TextStyle(fontWeight: FontWeight.w700)))]),
            const SizedBox(height: 8),
            Text('Android покажет системный запрос на запись экрана. Если Android предложит выбор, выбери весь экран. После согласия перейди в нужное приложение. Снимок создаётся только по нажатию «Снимок» в постоянном уведомлении и открывает системное меню «Поделиться»; выбери ChatGPT вручную. Уведомления и личные данные могут попасть в кадр. Не снимай пароли, PIN-коды, платежи и коды подтверждения.', style: theme.textTheme.bodyMedium),
          ],
        ))),
        const SizedBox(height: 14),
        FilledButton.icon(onPressed: _starting ? null : _start,
          icon: _starting ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.screen_share_outlined),
          label: Text(_starting ? 'Запрашиваю разрешение…' : 'Разрешить запись экрана')),
        if (_status != null) ...[const SizedBox(height: 12), Text(_status!)],
      ]),
    );
  }
}
