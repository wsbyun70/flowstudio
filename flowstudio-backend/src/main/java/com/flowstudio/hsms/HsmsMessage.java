package com.flowstudio.hsms;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * HSMS-SS (SEMI E37) immutable message. Copied from TAS without behavior change.
 */
public final class HsmsMessage {

    public static final byte SType_DataMessage  = 0;
    public static final byte SType_SelectReq    = 1;
    public static final byte SType_SelectRsp    = 2;
    public static final byte SType_DeselectReq  = 3;
    public static final byte SType_DeselectRsp  = 4;
    public static final byte SType_LinktestReq  = 5;
    public static final byte SType_LinktestRsp  = 6;
    public static final byte SType_RejectReq    = 7;
    public static final byte SType_SeparateReq  = 9;

    public static final byte SelectStatus_Accept          = 0;
    public static final byte SelectStatus_AlreadyActive   = 1;
    public static final byte SelectStatus_NotReady        = 2;
    public static final byte SelectStatus_ConnectExhaust  = 3;

    public static final short ControlSessionId = (short) 0xFFFF;

    public final short sessionId;
    public final byte headerByte2;
    public final byte headerByte3;
    public final byte pType;
    public final byte sType;
    public final int systemBytes;
    public final byte[] data;

    public HsmsMessage(short sessionId, byte hb2, byte hb3, byte pType, byte sType, int systemBytes, byte[] data) {
        this.sessionId   = sessionId;
        this.headerByte2 = hb2;
        this.headerByte3 = hb3;
        this.pType       = pType;
        this.sType       = sType;
        this.systemBytes = systemBytes;
        this.data        = (data != null) ? data : new byte[0];
    }

    public static HsmsMessage selectReq(short sessionId, int systemBytes) {
        return new HsmsMessage(sessionId, (byte) 0, (byte) 0, (byte) 0, SType_SelectReq, systemBytes, null);
    }

    public static HsmsMessage selectRsp(short sessionId, int systemBytes, byte status) {
        return new HsmsMessage(sessionId, (byte) 0, status, (byte) 0, SType_SelectRsp, systemBytes, null);
    }

    public static HsmsMessage linktestReq(int systemBytes) {
        return new HsmsMessage(ControlSessionId, (byte) 0, (byte) 0, (byte) 0, SType_LinktestReq, systemBytes, null);
    }

    public static HsmsMessage linktestRsp(int systemBytes) {
        return new HsmsMessage(ControlSessionId, (byte) 0, (byte) 0, (byte) 0, SType_LinktestRsp, systemBytes, null);
    }

    public static HsmsMessage separateReq(short sessionId, int systemBytes) {
        return new HsmsMessage(sessionId, (byte) 0, (byte) 0, (byte) 0, SType_SeparateReq, systemBytes, null);
    }

    public byte[] encode() {
        int len = 10 + data.length;
        ByteBuffer buf = ByteBuffer.allocate(4 + len);
        buf.putInt(len);
        buf.putShort(sessionId);
        buf.put(headerByte2);
        buf.put(headerByte3);
        buf.put(pType);
        buf.put(sType);
        buf.putInt(systemBytes);
        buf.put(data);
        return buf.array();
    }

    public static HsmsMessage read(DataInputStream in) throws IOException {
        int len;
        try {
            len = in.readInt();
        } catch (EOFException e) {
            return null;
        }
        if (len < 10) {
            throw new IOException("Invalid HSMS message length: " + len);
        }
        byte[] header = new byte[10];
        in.readFully(header);
        byte[] data = new byte[len - 10];
        if (data.length > 0) in.readFully(data);

        ByteBuffer h = ByteBuffer.wrap(header);
        short sessionId = h.getShort();
        byte  hb2       = h.get();
        byte  hb3       = h.get();
        byte  pType     = h.get();
        byte  sType     = h.get();
        int   sysBytes  = h.getInt();
        return new HsmsMessage(sessionId, hb2, hb3, pType, sType, sysBytes, data);
    }

    public boolean isDataMessage()    { return sType == SType_DataMessage; }
    public boolean isControlMessage() { return sType != SType_DataMessage; }

    public boolean isWbit() {
        return sType == SType_DataMessage && (headerByte2 & 0x80) != 0;
    }

    public int getStream()   { return headerByte2 & 0x7F; }
    public int getFunction() { return headerByte3 & 0xFF; }

    public HsmsMessage withSystemBytes(int newSb) {
        return new HsmsMessage(sessionId, headerByte2, headerByte3, pType, sType, newSb, data);
    }

    public HsmsMessage withSessionId(short newSessionId) {
        return new HsmsMessage(newSessionId, headerByte2, headerByte3, pType, sType, systemBytes, data);
    }

    public static HsmsMessage fromWireBody(byte[] body) {
        if (body == null || body.length < 10) {
            throw new IllegalArgumentException("body too short: " + (body == null ? -1 : body.length));
        }
        ByteBuffer b = ByteBuffer.wrap(body);
        short sId   = b.getShort();
        byte  hb2   = b.get();
        byte  hb3   = b.get();
        byte  pType = b.get();
        byte  sType = b.get();
        int   sysB  = b.getInt();
        byte[] data = new byte[body.length - 10];
        if (data.length > 0) System.arraycopy(body, 10, data, 0, data.length);
        return new HsmsMessage(sId, hb2, hb3, pType, sType, sysB, data);
    }

    @Override
    public String toString() {
        String sTypeName;
        switch (sType) {
            case SType_DataMessage:  sTypeName = "Data"; break;
            case SType_SelectReq:    sTypeName = "Select.req"; break;
            case SType_SelectRsp:    sTypeName = "Select.rsp"; break;
            case SType_DeselectReq:  sTypeName = "Deselect.req"; break;
            case SType_DeselectRsp:  sTypeName = "Deselect.rsp"; break;
            case SType_LinktestReq:  sTypeName = "Linktest.req"; break;
            case SType_LinktestRsp:  sTypeName = "Linktest.rsp"; break;
            case SType_RejectReq:    sTypeName = "Reject.req"; break;
            case SType_SeparateReq:  sTypeName = "Separate.req"; break;
            default: sTypeName = "sType=" + sType;
        }
        return "HsmsMessage[" + sTypeName + ", sId=" + (sessionId & 0xFFFF)
                + ", sysBytes=" + systemBytes + ", dataLen=" + data.length + "]";
    }
}
