#include "vss_output_timing.h"
#include <cassert>

int main()
{
    assert(vssOutputHalfPeriod(60, 6000, false) == 5000); // 100 Hz
    assert(vssOutputHalfPeriod(60, 6000, true) == 3105); // 60 mph
    assert(vssOutputHalfPeriod(300, 25500, false) == 500); // 1 kHz limit
    assert(vssOutputHalfPeriod(0, 6000, false) == 0);
    assert(vssOutputHalfPeriod(60, 0, false) == 0);
    assert(vssOutputHalfPeriod(UINT16_MAX, 25500, true) == 0);

    VssOutputTiming output;
    assert(!output.tick(0, 0));
    assert(output.tick(UINT32_MAX - 2499, 5000) && output.high);
    assert(!output.tick(2499, 5000));
    assert(output.tick(2500, 5000) && !output.high);
    assert(output.tick(7500, 5000) && output.high);
    assert(output.tick(21000, 5000) && !output.high);
    assert(!output.tick(21001, 5000));
    assert(output.tick(26000, 5000) && output.high);
    assert(output.tick(26001, 0) && !output.high);
    assert(!output.tick(26002, 0));
    assert(output.tick(26003, 5000) && output.high);
}
