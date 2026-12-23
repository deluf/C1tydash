This project is a custom android dashboard app running on an aftermarket android-based touch screen head unit installed in a citroen c1 2010.

The head unit brand is junsun, the specs are:
- Android 14 kernel 4.14.133+ (according to the chinese manufacturer, could be older)
- 6GB RAM / 128GB storage / 8 core CPU
- 1280x720 resolution 10.1 inches display

Connected via UART over USB, there is a microcontroller (you can assume its an Arduino or an ESP32, but it's not important) that controls a WS2812B led strip through the FastLED library.

Whatever you do, you can safely fine tune for this specific setup: the app will only ever run under the specific conditions stated above (concrete example: fine tune the user interface for this specific resolution).

The look and feel of the user interface should be apple car-play like.

You do not have direct access to the real device, however, you have android studio installed in ~/Documents/apps/android-studio/bin (in path) - we are going to use that to develop the application.
