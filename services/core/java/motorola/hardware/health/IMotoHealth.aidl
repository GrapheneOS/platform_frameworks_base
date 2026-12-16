package motorola.hardware.health;

// Charging controls from the Motorola health HAL. Keep the original AIDL method IDs.
interface IMotoHealth {
    const int SUCCESS = 0;
    const int NO_LIMIT = -1;
    int setChgLimits(int lower, int upper) = 1;
    int getChgDisabled() = 2;
}
