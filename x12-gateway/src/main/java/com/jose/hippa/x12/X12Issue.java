// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

/**
 * A syntax or implementation problem in a received interchange, with the codes a 999 (or TA1) reports.
 *
 * @param level        where it was found
 * @param segmentId    segment id (IK301), or the missing segment's id
 * @param position     1-based position in the transaction set (IK302), 0 if not applicable
 * @param loopId       loop id (IK303), may be empty
 * @param segmentCode  IK304 segment syntax error code (1..8), empty for element errors and envelope errors
 * @param element      element position for an element error (IK401), 0 when none
 * @param elementCode  IK403 element syntax error code (1..13), empty when none
 * @param code         for TRANSACTION/GROUP/INTERCHANGE level: IK502 / AK905 / TA105 code
 * @param text         human readable description (for logs, never contains data values)
 */
public record X12Issue(Level level, String segmentId, int position, String loopId, String segmentCode,
                       int element, String elementCode, String code, String text) {

    public enum Level { INTERCHANGE, GROUP, TRANSACTION, SEGMENT }

    public static X12Issue interchange(String ta105, String text) {
        return new X12Issue(Level.INTERCHANGE, "ISA", 0, "", "", 0, "", ta105, text);
    }

    public static X12Issue group(String ak905, String text) {
        return new X12Issue(Level.GROUP, "GS", 0, "", "", 0, "", ak905, text);
    }

    /** Transaction-level error (IK502), e.g. 4 = number of included segments does not match actual count. */
    public static X12Issue transaction(String ik502, String text) {
        return new X12Issue(Level.TRANSACTION, "ST", 0, "", "", 0, "", ik502, text);
    }

    /** Segment error (IK3): ik304 3 = required segment missing, 8 = segment has data element errors, ... */
    public static X12Issue segment(String segmentId, int position, String loopId, String ik304, String text) {
        return new X12Issue(Level.SEGMENT, segmentId, position, loopId, ik304, 0, "", "", text);
    }

    /** Element error (IK3 with IK304 = 8, plus IK4): ik403 1 = required element missing, 7 = invalid code value, ... */
    public static X12Issue element(String segmentId, int position, String loopId, int element, String ik403, String text) {
        return new X12Issue(Level.SEGMENT, segmentId, position, loopId, "8", element, ik403, "", text);
    }
}
