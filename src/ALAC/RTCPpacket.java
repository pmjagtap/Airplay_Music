package ALAC;


import java.nio.*;

// RR: Receiver Report RTCP Packet

//0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
//|V=2|P| Resrv   |     PT=211    |             length            |
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
//|                     SSRC of packet sender                     |
//+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+=+
//|      Packet Received NTP timestamp, most significant word     |
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
//|      Packet Received NTP timestamp, least significant word    |
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
//|              Packet Received RTP timestamp                    |
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
//|              Packet Received RTP timestamp                    |
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
//|     Packet Presented NTP timestamp, most significant word     |
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
//|     Packet Presented NTP timestamp, least significant word    |
//+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+


class RTCPpacket {

    final static int HEADER_SIZE = 8;
    final static int BODY_SIZE = 24;

	public int Version;			// Version number 2
    public int Padding;			// Padding of packet
    public int RC; 				// Reception report count = 1 for one receiver
    public int PayloadType;		// 201 for Receiver Report,211 for IDMS
    public int length;			// 32-bit words minus one, (including the header and any padding)
    public int Ssrc;			// Ssrc of sender

    public long long1;
    //public int PktRecvRtpTime;
    public long long2;
    public long long3;
    
	public byte[] header;	//Bitstream of header
	public byte[] body;		//Bitstream of the body

    // Constructor from field values
    public RTCPpacket(long src_ntp, long recv_ntp, long send_ntp) {
    	Version = 2;
    	Padding = 0;
    	RC = 0;
    	PayloadType = 211;
    	length = 7;			
    	//Other fields not used

    	this.long1 = src_ntp;
    	//this.PktRecvRtpTime = pkt_rev_rtp;
    	this.long2=recv_ntp;
    	this.long3 = send_ntp;
    	
    	//Construct the bitstreams
    	header = new byte[HEADER_SIZE];
    	body = new byte[BODY_SIZE];

   		header[0] = (byte)(Version << 6 | Padding << 5 | RC);
        header[1] = (byte)(PayloadType & 0xFF);
        header[2] = (byte)(length >> 8);
        header[3] = (byte)(length & 0xFF); 
        header[4] = (byte)(Ssrc >> 24);
        header[5] = (byte)(Ssrc >> 16);
        header[6] = (byte)(Ssrc >> 8);
        header[7] = (byte)(Ssrc & 0xFF);

		ByteBuffer bb = ByteBuffer.wrap(body);
		//bb.putInt(MediaSteramId);
		bb.putLong(long1);
		bb.putLong(long2);
		bb.putLong(long3);
    }

    // Constructor from bit stream
    public RTCPpacket(byte[] packet, int packet_size) {

    	header = new byte[HEADER_SIZE];
    	body = new byte[BODY_SIZE];

        System.arraycopy(packet, 0, header, 0, HEADER_SIZE);
        System.arraycopy(packet, HEADER_SIZE, body, 0, BODY_SIZE);

    	// Parse header fields
        Version = (header[0] & 0xFF) >> 6;
        PayloadType = header[1] & 0xFF;
        length = (header[3] & 0xFF) + ((header[2] & 0xFF) << 8);
        Ssrc = (header[7] & 0xFF) + ((header[6] & 0xFF) << 8) + ((header[5] & 0xFF) << 16) + ((header[4] & 0xFF) << 24);

    	// Parse body fields
    	ByteBuffer bb = ByteBuffer.wrap(body); // big-endian by default
    	long1 = bb.getLong();
    	long2 = bb.getLong();
    	long3 = bb.getLong();
    }

    //--------------------------
    //getpacket: returns the packet bitstream and its length
    //--------------------------
    public int getpacket(byte[] packet)
    {
        //construct the packet = header + body
        System.arraycopy(header, 0, packet, 0, HEADER_SIZE);
        System.arraycopy(body, 0, packet, HEADER_SIZE, BODY_SIZE);

        //return total size of the packet
        return (BODY_SIZE + HEADER_SIZE);
    }

    //--------------------------
    //getlength: return the total length of the RTCP packet
    //--------------------------
    public int getlength() {
        return (BODY_SIZE + HEADER_SIZE);
    }


}

class RTCP_PacketTyp212 {

    final static int HEADER_SIZE = 4;
    final static int BODY_SIZE = 16;

	public int Version;			// Version number 2
    public int Padding;			// Padding of packet
    public int RC; 				// Reception report count = 1 for one receiver
    public int PayloadType;		// 201 for Receiver Report,211 for IDMS
    public int length;			// 32-bit words minus one, (including the header and any padding)

    public int int_1;	//Buffered(old) RTP media packet timestamp which is being played.
    public long long1;	//time at which the report was sent
    public int int_2;	//Latest RTP media's timestamp 
    
	public byte[] header;	//Bitstream of header
	public byte[] body;		//Bitstream of the body

    // Constructor from field values
    public RTCP_PacketTyp212(int int_1, /*int*/long long1,int int_2) {
    	Version = 2;
    	Padding = 0;
    	RC = 0;
    	PayloadType = 212;
    	length = 7;			//Found on wireshark of working sw
    	//Other fields not used

    	this.long1 = long1;
    	this.int_1 = int_1;
    	this.int_2 = int_2;
    	
    	//this.PktRecvRtpTime = pkt_rev_rtp;
    	
    	//Construct the bitstreams
    	header = new byte[HEADER_SIZE];
    	body = new byte[BODY_SIZE];

   		header[0] = (byte)(Version << 6 | Padding << 5 | RC);
        header[1] = (byte)(PayloadType & 0xFF);
        header[2] = (byte)(length >> 8);
        header[3] = (byte)(length & 0xFF); 

		ByteBuffer bb = ByteBuffer.wrap(body);
		//bb.putInt(MediaSteramId);
		bb.putInt(int_1);	//Time stamp of (old)RTP, pkt being played ?
		bb.putLong(long1);	//NTP Timestamp
		bb.putInt(int_2);	////Time stamp of (new)RTP, pkt being buffered?
    }
    
    //--------------------------
    //getpacket: returns the packet bitstream and its length
    //--------------------------
    public int getpacket(byte[] packet)
    {
        //construct the packet = header + body
        System.arraycopy(header, 0, packet, 0, HEADER_SIZE);
        System.arraycopy(body, 0, packet, HEADER_SIZE, BODY_SIZE);

        //return total size of the packet
        return (BODY_SIZE + HEADER_SIZE);
    }
    
    //--------------------------
    //getlength: return the total length of the RTCP packet
    //--------------------------
    public int getlength() {
        return (BODY_SIZE + HEADER_SIZE);
    }
}