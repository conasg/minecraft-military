package com.conasg.modernengineering.mc;

/** Which domain a multi-block wall monitor displays. */
public enum MonitorKind {
    /** Data Network Monitor: Mode 0 = Scrollable Device List (ON/OFF & DEL), Mode 1 = Data Topology Diagram. */
    DATA,
    /** Power Grid Monitor: Mode 0 = Analog Dials & Rolling Graphs, Mode 1 = Simplified Power Grid Diagram. */
    POWER
}
