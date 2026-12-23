#include <FastLED.h>

/**
 * Looking at the connector from the metal pads side (not from the two plastic clips side)
 * Connector facing down, wires entering up
 * 
 * 5v | dIN | GND | dOUT
 */ 

#define LED_PIN     8
#define NUM_LEDS    4
#define LED_TYPE    WS2812B
#define COLOR_ORDER GRB

CRGB leds[NUM_LEDS];


void setup() 
{
    Serial.begin(115200);

    FastLED.addLeds<LED_TYPE, LED_PIN, COLOR_ORDER>(leds, NUM_LEDS).setCorrection(TypicalLEDStrip);
    FastLED.setBrightness(255);
    FastLED.setTemperature(OvercastSky);

    fill_solid(leds, NUM_LEDS, CRGB::White);
    FastLED.show();
}


// const int cycleDelayMs = 50; 

// void colorCycle() 
// {
//     static unsigned long lastUpdate = 0;
    
//     if (millis() - lastUpdate > cycleDelayMs) 
//     {
//         lastUpdate = millis();
//         static uint8_t cycleHue = 0;
        
//         fill_solid(leds, NUM_LEDS, CHSV(cycleHue, 255, 255));
//         FastLED.show();
//         cycleHue++;
//     }
// }

void loop() 
{
    //colorCycle();
}
