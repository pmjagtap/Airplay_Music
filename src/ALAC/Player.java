package ALAC;

import java.io.*;
import java.net.*;
import java.util.*;
import java.awt.event.*;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioFormat.Encoding;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;
import javax.swing.Timer;


public class Player {

    //RTP variables:
    //----------------
    DatagramSocket RTCPsocket;        //socket to be used to send and receive UDP packets
    static int RTCP_CLIENT_CTRL_PORT = 5001; //port where the client will send the RTCP packets
    static int RTCP_CLIENT_TIME_PORT = 5002;
    static int RTP_SESSION = 1452369851;
    int RTP_TimeStamp,RTP_PktSeqNo;
    final int RTP_TIMESTAMP_START = 100000;
    final int RTP_PKTSEQ_START = 10000;
    
    RTCP_RecvThread rtcp_recv;
    static boolean IsRTCP_CtrlRunning = false; 
    
    Timer RTCP_timer; //timer used to send data through RTCP control port
    RTP_Sender RTPSender;
    
    //RTSP variables
    final int FRAME_SZ = 352;
    //----------------
    //rtsp states 
    final static int INIT = 0;
    final static int OPTION_OK = 1;
    final static int ANNOUNCE_OK = 2;
    final static int SETUP_OK = 3;
    final static int RECORD_OK = 4;
    final static int PAUSE_OK = 5;
    static int state = INIT;            //RTSP state == INIT or READY or PLAYING
    Socket RTSPsocket;           //socket used to send/receive RTSP messages
    InetAddress ServerIPAddr;

    //input and output stream filters
    static BufferedReader RTSPBufferedReader;
    static BufferedWriter RTSPBufferedWriter;
    int RTSPSeqNb = 0;           //Sequence number of RTSP messages within the session
    String RTSPid = "";              // ID of the RTSP session (given by the RTSP Server)

    final static String CRLF = "\r\n";

    //RTCP variables
    //----------------
    DatagramSocket RTPsocket;          //UDP socket for sending RTCP packets
    final static int RTP_PERIOD = 10;       //How often to send RTP packets (mSec)
    final static int RTP_CLIENT_PORT = 5003;
    static int RTP_SERV_PORT = 6003;		//port where the client will send the RTP packets
    static int RTCP_SERV_TIME_PORT = 6002;	//port where the client will send the RTCP packets
    static int RTCP_SERV_CTRL_PORT = 6001;
    static int RTCP_AUDIO_LAT = 4096;

    //-------------C++ Encoder lib init----------------
    static {
    	//System.out.println(System.getProperty("java.library.path"));
        System.loadLibrary("ALACEncoder"); // ALACEncoder.dll (Windows)
     }    
    private native int Encode(byte theReadBuffer[], int inputDataBytesCnt, byte theWriteBuffer[]);
    private native int  HelloWorld();
    //--------------------------
    //Constructor
    //--------------------------
    private static Player theClient;
    
    public Player() {

        //init timer
        //--------------------------
        RTCP_timer = new Timer(2000, new RTCP_Sendertimer());
        RTCP_timer.setInitialDelay(1000);
        RTCP_timer.setCoalesce(true);

        RTPSender = new RTP_Sender(8);
        
        rtcp_recv = new RTCP_RecvThread();
        rtcp_recv.setPriority(Thread.MIN_PRIORITY);
        rtcp_recv.start();
        
        theClient = this;
    }
    //------------------------------------
    //Handler for buttons
    //------------------------------------
    //Handler for Play button
    //-----------------------
    void Buffer_AudioPacket(AudioInputStream AudioInStream, ArrayList<byte[]> AudioCaptureBuff)
    {
    	int AudStreamCnt = 0;
    	try
    	{
    		AudStreamCnt = AudioInStream.available();
    		if(AudStreamCnt > 0 )
			 {
    			byte AudioCap[] = new byte[AudStreamCnt];
   			 	AudStreamCnt = AudioInStream.read(AudioCap,0,AudStreamCnt);
   			 	if(AudStreamCnt < 10000)   			 	
   			 		AudioCaptureBuff.add(AudioCap);

   			 	//System.out.println("New Buff Sz = " + AudStreamCnt + ", Tot count = " + AudioCaptureBuff.size());    			 	
			}
    	}catch (Exception e)
    	{
    		System.out.println("Exception 0: "+e);
    	}
    }

    void Send_RTPAudio(byte[] audio_payload, int data_len) throws IOException
    {
    	RTPpacket rtp_packet;
    	//create an RTPpacket object from audio payload
        rtp_packet = new RTPpacket(96,RTP_PktSeqNo,RTP_TimeStamp,audio_payload,data_len);

        try 
        {
            DatagramPacket dp = new DatagramPacket(rtp_packet.packet, rtp_packet.packet.length, ServerIPAddr, RTP_SERV_PORT);
            RTPsocket.send(dp);
            
            //---update following counter for enxt round---
            RTP_TimeStamp+=FRAME_SZ;
            RTP_PktSeqNo+=1;
        } catch (InterruptedIOException iioe) {
            System.out.println("Nothing to read");
        } catch (IOException ioe) {
            System.out.println("Exception 1: "+ioe);
            throw ioe;
        }
    }
    
   
    //Handler for Setup button
    //-----------------------
    public void SetVolume(int vol)
    {
        RTSPSeqNb++;
        sendParamRequest("SET_PARAMETER","volume: " + vol);	
    }
    public void SetLatency(int latency)
    {
    	RTCP_AUDIO_LAT = (latency *  44100) / 1000;
    }
    public int ConnectAirplay(String IpAddr, String Port){
        
        if (state >= SETUP_OK)
        {
        	/*RTSPSeqNb++;
        	sendRequest("FLUSH");
        	parseServerResponse();*/
        	Set_RTPThreadState(false);
        	Set_RTCPThreadState(false);  
        	
            RTSPSeqNb++;
            sendRequest("TEARDOWN");
            parseServerResponse();
            //if(parseServerResponse() != 200) return;
            
            System.out.println("Req TEARDOWN: Ok");
		    state = INIT;
                          
    		try
    		{
   			 if(RTPsocket != null)
				 RTPsocket.close();
   			 
   			 if(RTCPsocket != null)
				 RTCPsocket.close();
			 
			 if(RTSPsocket != null)
             	RTSPsocket.close();
    		}catch(Exception e1)
    		{  }
            return 0;
        }
        
        try
        {
            ServerIPAddr = InetAddress.getByName(IpAddr);                
            //Establish a TCP connection with the server to exchange RTSP messages
            //------------------
            if(RTSPsocket != null)
            	RTSPsocket.close();
            RTSPsocket = new Socket(ServerIPAddr, Integer.valueOf(Port) );
            //RTSPsocket.setTcpNoDelay(true);
            RTSPsocket.setSoTimeout(7000);
            //Establish a UDP connection with the server to exchange RTCP control packets
            //------------------

            //Set input and output stream filters:
            if(RTSPBufferedReader != null)
            	RTSPBufferedReader.close();
            if(RTSPBufferedWriter != null)
            	RTSPBufferedWriter.close();
            RTSPBufferedReader = new BufferedReader(new InputStreamReader(RTSPsocket.getInputStream()));
            RTSPBufferedWriter = new BufferedWriter(new OutputStreamWriter(RTSPsocket.getOutputStream()));
        }catch(Exception E)
        {
        	return -1;
        }
        
        //Init non-blocking RTPsocket that will be used to receive data
        try 
        {
        	if(RTCPsocket != null)
        		RTCPsocket.close();
            //construct a new DatagramSocket to receive RTP packets from the server, on port RTP_RCV_PORT
        	RTCPsocket = new DatagramSocket(RTCP_CLIENT_TIME_PORT);
            
        	if(RTPsocket!= null)
        		RTPsocket.close();
        	
        	RTPsocket = new DatagramSocket(RTP_CLIENT_PORT);
            //UDP socket for sending QoS RTCP packets
            //RTCPsocket = new DatagramSocket();
            //RTCPsocket.setSoTimeout(20);
            //set TimeOut value of the socket to 5msec.
            //RTPsocket.setSoTimeout(5);
        }
        catch (SocketException se)
        {
            System.out.println("Socket exception: "+se);
            return -1;
        }

        
        //init RTSP sequence number
        RTSPSeqNb = 1;
        RTP_PktSeqNo = RTP_PKTSEQ_START;
        RTP_TimeStamp = RTP_TIMESTAMP_START;
        //Send OPTIONS message to the server
        sendRequest("OPTIONS");
        //Wait for the response               
        if(parseServerResponse() != 200) return -1;
        System.out.println("Req OPTIONS: Ok");
        state = OPTION_OK;
        
        RTSPSeqNb++;
        sendRequest("ANNOUNCE");
        if(parseServerResponse() != 200) return -1;
        System.out.println("Req ANNOUNCE: Ok");
    	state = ANNOUNCE_OK;
    	
    	RTSPSeqNb++;
     	sendRequest("SETUP");
     	if(parseServerResponse() != 200) return -1;
     	state = SETUP_OK;
        System.out.println("Req SETUP: Ok");
        Set_RTCPThreadState(true);
        
        RTSPSeqNb++;
        sendRequest("RECORD");            
        if(parseServerResponse() != 200) return -1;           
        
        state = RECORD_OK;
        System.out.println("Req RECORD: Ok");   
        
        RTSPSeqNb++;
        sendParamRequest("SET_PARAMETER","volume: -15.000000");
        parseServerResponse();
        
        RTSPSeqNb++;
        sendParamRequest("SET_PARAMETER","progress: 0/0/0");
        parseServerResponse();
        
        Set_RTPThreadState(true);
        //else if state != INIT then do nothing
        return 0;
    }
    
    private void Set_RTCPThreadState(boolean IsStart)
    {
    	if(IsStart)
    	{    		
    		IsRTCP_CtrlRunning = true;
    		rtcp_recv.notifyThread();
    	}
    	else
    	{    		
    		IsRTCP_CtrlRunning = false;

    	}
    }

    private void Set_RTPThreadState(boolean IsStart)
    {
    	if(IsStart)
    	{
    		RTCP_timer.start();
    		RTPSender.StartTask();	
    	}
    	else
    	{
    		RTCP_timer.stop();
    		RTPSender.StopTask();
    	}
    }
    
    //------------------------------------
    // Send RTCP control packets for QoS feedback
    //------------------------------------
    private class RTCP_RecvThread extends Thread 
    {
	// Stats variables
	private synchronized void notifyThread()
	{
		try
		{
			notify();
		}catch(IllegalMonitorStateException e)
		{  }
	}
    public synchronized void run()
    {     
    	byte[] buf = new byte[128];  
    	//Construct a DatagramPacket to receive data from the UDP socket
        DatagramPacket udp_pkt = new DatagramPacket(buf, buf.length);
        long ntp,src_ntp;       
        
        while(true)
        {
        	 try
        	 {
        		 if(!IsRTCP_CtrlRunning)
        		 {        			 
        	    	wait();
        		 }
        	 }catch (Exception ie) { }
        	 
             try
             {
                 //receive the DP from the socket, save time for stats
            	 if(RTCPsocket.isClosed())
            		 continue;
            	 RTCPsocket.receive(udp_pkt);	//Ignore recvd data ?
            	 ntp =  TimeStamp.getCurrentTime().ntpValue();		//get our NTP time stamp 
            	 
                 //create an RTCPpacket object from the DP
                 RTCPpacket rtcp_packet = new RTCPpacket(udp_pkt.getData(), udp_pkt.getLength());                
                 src_ntp = rtcp_packet.long3;	//Send received ntp time and our ntp timestamps below so sender(spk) find round delay               

                 rtcp_packet = new RTCPpacket(src_ntp, ntp, ntp);
                 int packet_length = rtcp_packet.getlength();
                 byte[] packet_bits = new byte[packet_length];
                 rtcp_packet.getpacket(packet_bits);

                 try {
                     DatagramPacket dp = new DatagramPacket(packet_bits, packet_length, ServerIPAddr, RTCP_SERV_TIME_PORT);
                     RTCPsocket.send(dp);
                 } catch (InterruptedIOException iioe) {
                     System.out.println("Nothing to read");
                 } catch (IOException ioe) {
                     System.out.println("Exception 3: "+ioe);
                 }
             }
             catch (InterruptedIOException iioe) {
                 System.out.println("Nothing to read");
             }
             catch (IOException ioe) {
                 //System.out.println("Exception 4: "+ioe);
             }catch(Exception e)
             {}
         }
    }
   }
    
    
    void RTCP_Ctrl_1stSend()
    {
    	
    	 try
         {
	         DatagramSocket RTCP_socket = new DatagramSocket(RTCP_CLIENT_CTRL_PORT); 

         	//Latancy calc > Req latency buffer = inter RTP pkt delay(10ms) * No pa RTP packet gap
	         //for 0.250 req latency = 0.008 * ? > 0.250 / 0.008 = 31.25 packet, given timestamp inc per packet is 352 thus, 352 * 31.25 = 11000 RTP frame buff gap
           	int rtptime_1,rtptime_2;
           	long ntp;
           	ntp = TimeStamp.getCurrentTime().ntpValue();

           	rtptime_2 = RTP_TimeStamp;	//Buffer latency start 2 RTP pkt from latest pkt

           	rtptime_1 = rtptime_2 - RTCP_AUDIO_LAT;		//Buffer latency ends x RTP pkt from latest pkt
           	
           	 
	         RTCP_PacketTyp212 rtcp_packet = new RTCP_PacketTyp212(rtptime_1, ntp, rtptime_2);        
	         rtcp_packet.header[0] = (byte)0x90;
	         
             int packet_length = rtcp_packet.getlength();
             byte[] packet_bits = new byte[packet_length];
             rtcp_packet.getpacket(packet_bits);

             DatagramPacket dp = new DatagramPacket(packet_bits, packet_length, ServerIPAddr, RTCP_SERV_CTRL_PORT);
             RTCP_socket.send(dp);
             //System.out.println("RTCP");
             RTCP_socket.close();
         }
         catch (InterruptedIOException iioe) {
             System.out.println("Nothing to read");
         }
         catch (IOException ioe) {
             System.out.println("Exception 5: "+ioe);
         }

    }
    //------------------------------------
    //Handler for RTP/RTCP timer
    //------------------------------------
    class RTCP_Sendertimer implements ActionListener {

        public void actionPerformed(ActionEvent e) {
                    
            try
            {
            	
            	DatagramSocket RTCP_socket = new DatagramSocket(RTCP_CLIENT_CTRL_PORT);  
            	
            	TimeStamp NTP_NOW = TimeStamp.getCurrentTime();
            	long ntplong_now = NTP_NOW.ntpValue();

               	int rtptime_1,rtptime_2;
               	
               	rtptime_2 = RTP_TimeStamp;	//Buffer latency start 2 RTP pkt from latest pkt

               	rtptime_1 = rtptime_2 - RTCP_AUDIO_LAT;		//Buffer latency ends x RTP pkt from latest pkt
	           	
	           	RTCP_PacketTyp212 rtcp_packet = new RTCP_PacketTyp212(rtptime_1, ntplong_now, rtptime_2);
                int packet_length = rtcp_packet.getlength();
                byte[] packet_bits = new byte[packet_length];
                rtcp_packet.getpacket(packet_bits);

                DatagramPacket dp = new DatagramPacket(packet_bits, packet_length, ServerIPAddr, RTCP_SERV_CTRL_PORT);
                RTCP_socket.send(dp);
                //System.out.println("RTCP");
                RTCP_socket.close();
            }
            catch (InterruptedIOException iioe) {
                System.out.println("Nothing to read");
            }
            catch (IOException ioe) {
            	System.out.println("Exception 5: "+ioe);
            }
        }
    }
    
    class RTP_Sender
    {
    	private java.util.Timer rtpTimer;
    	private TimerTask RTP_sendTask;
        private int interval;
        private int len,len1,status,rtp_round,rtp_send_escalate = 440;       
        private int rtp_sendCurrIndex;
        
        private byte theReadBuffer1[] = new byte[2048];	//Assuming (3 x 2756) / 5
        private byte theWriteBuffer[] = new byte[16400];        
        byte theReadBuffer[],RTP_SendBuff[] = new byte[0];
        
        AudioInputStream AudioInStream;
        TargetDataLine Audioline = null;
        ArrayList<byte[]> AudioCaptureBuff = new ArrayList<byte[]>();
        
    	public RTP_Sender(int interval)
    	{
            this.interval = interval;
        }
    	
    	class RTP_SendTimer extends TimerTask
    	{
    		@Override
    		public void run() 
    		{
    			final int mBytesPerFrame = FRAME_SZ << 2;//mBytes = fmtp max frames * (samples/frame) x n channel    			
        		Buffer_AudioPacket(AudioInStream,AudioCaptureBuff);
        	
        		/*
        		// Silence test
        		if(AudioCaptureBuff.size() > 0)
        			AudioCaptureBuff.remove(0);
        		status = theClient.Encode(theReadBuffer1, mBytesPerFrame, theWriteBuffer);
  				 try {
					Send_RTPAudio(theWriteBuffer, status >> 16);						
				} catch (IOException e) {
					// TODO Auto-generated catch block
					e.printStackTrace();
				}
  				 */
        		 rtp_round++;
           		 if(rtp_round >= rtp_send_escalate)	//every 3.52 sec(3.52/0.008=440 count) one mssing frame is added to keep 44100 samples /sec rate
           		 {
           			rtp_round = 0;
           			len1 = 2;
           		 }else
           			len1 = 1;
           		 
           		 while(len1 > 0)
           		 {
           			len1--;
           			
           			len =  RTP_SendBuff.length - rtp_sendCurrIndex;            	
            		if(len < mBytesPerFrame && AudioCaptureBuff.size() > 0)
               		 {
               			 theReadBuffer = AudioCaptureBuff.get(0);
               			 //len = RTP_SendBuff.length - rtp_sendCurrIndex;
               			 byte tempbuff[] = new byte[theReadBuffer.length + len];
               			 System.arraycopy(RTP_SendBuff,rtp_sendCurrIndex,tempbuff,0,len);
               			 System.arraycopy(theReadBuffer,0,tempbuff,len,theReadBuffer.length);
               			 
               			 RTP_SendBuff = new byte[tempbuff.length];
               			 System.arraycopy(tempbuff,0,RTP_SendBuff,0,tempbuff.length);        			 
               			 rtp_sendCurrIndex = 0;           			         			 
               			 AudioCaptureBuff.remove(0);
               			 len = RTP_SendBuff.length;
               			 
                		 if(AudioCaptureBuff.size() >= 1)
                			rtp_send_escalate = 110;
                		 else
                			rtp_send_escalate = 440;
                		 
                		 //System.out.println("Buff count = " + AudioCaptureBuff.size());
                   		 
               		 }else if(len < mBytesPerFrame)
               		 {
               			 //System.out.println("No audio buffered");
               			 return;
               		 }
            		
               		 if(len >= mBytesPerFrame)	//Another check ?
               		 {
               			 System.arraycopy(RTP_SendBuff, rtp_sendCurrIndex, theReadBuffer1, 0, mBytesPerFrame);
               			 status = theClient.Encode(theReadBuffer1, mBytesPerFrame, theWriteBuffer);  
               			 rtp_sendCurrIndex+=mBytesPerFrame;	           			 
               			
           				 //System.out.println("Enc = " + mBytesPerFrame + " Out = " +(status >> 16));
           				 try {
    						Send_RTPAudio(theWriteBuffer, status >> 16);						
    					} catch (IOException e) {
    						// TODO Auto-generated catch block
    						e.printStackTrace();
    					}
               		 }
               		 
           		 }
        		

           		 /*
           		 // Block below looped in while(){} above
           		 rtp_round++;
           		 if(rtp_round >= rtp_send_escalate)	//every 3.52 sec(3.52/0.008=440 count) one mssing frame is added to keep 44100 samples /sec rate
           		 {           			
           			len =  RTP_SendBuff.length - rtp_sendCurrIndex;
           			if(len >= mBytesPerFrame)	//Another check ?
	           		 {
	           			 System.arraycopy(RTP_SendBuff, rtp_sendCurrIndex, theReadBuffer1, 0, mBytesPerFrame);
	           			 status = theClient.Encode(theReadBuffer1, mBytesPerFrame, theWriteBuffer);  
	           			 rtp_sendCurrIndex+=mBytesPerFrame;
	       				 try {
							Send_RTPAudio(theWriteBuffer, status >> 16);
							rtp_round = 0;
						} catch (IOException e) {
							// TODO Auto-generated catch block
							e.printStackTrace();
						}
	           		 }else
	           		 {
	           			 while(len < mBytesPerFrame && AudioCaptureBuff.size() > 0)
	           			 {
	           				 theReadBuffer = AudioCaptureBuff.get(0);
	              			 len1 = RTP_SendBuff.length - rtp_sendCurrIndex;
	              			 byte tempbuff[] = new byte[theReadBuffer.length + len1];
	              			 System.arraycopy(RTP_SendBuff,rtp_sendCurrIndex,tempbuff,0,len1);
	              			 System.arraycopy(theReadBuffer,0,tempbuff,len1,theReadBuffer.length);
	              			 
	              			 RTP_SendBuff = new byte[tempbuff.length];
	              			 System.arraycopy(tempbuff,0,RTP_SendBuff,0,tempbuff.length);        			 
	              			 rtp_sendCurrIndex = 0;
	              			 	              			 
	              			 AudioCaptureBuff.remove(0);
	              			 len = RTP_SendBuff.length;
	           			 }
	           			 
	           			 if(len >= mBytesPerFrame)
	           			 {
	              			 System.arraycopy(RTP_SendBuff, rtp_sendCurrIndex, theReadBuffer1, 0, mBytesPerFrame);
		           			 status = theClient.Encode(theReadBuffer1, mBytesPerFrame, theWriteBuffer); 
		           			 rtp_sendCurrIndex+=mBytesPerFrame;	
		           			
		           			try {
								Send_RTPAudio(theWriteBuffer, status >> 16);
								rtp_round = 0;
							} catch (IOException e) {
								// TODO Auto-generated catch block
								e.printStackTrace();
							}
	           			 }else
	           				System.out.println("audio frame missed");
	           		 }
           		 }
           		 */
           		 
                
    		}
    	}
		
		public void StartTask()
		{
			len = rtp_sendCurrIndex = rtp_round = 0;			

			//rtcp_send = 125-1;
			RTP_sendTask =  new RTP_SendTimer();
			rtpTimer = new java.util.Timer();
			
			AudioCaptureBuff.clear();
            try
            {
                Audioline = AudioSystem.getTargetDataLine(new AudioFormat(Encoding.PCM_SIGNED, 44100,16,2,4,44100 ,false));	//Stereo = Encoding.PCM_SIGNED, 44100,16,2,4,44100
                Audioline.open();
       		 	Audioline.start();
       		 	System.out.println("capturing...");
            }catch(Exception e)
            { }
            AudioInStream = new AudioInputStream(Audioline);            
			
            RTCP_Ctrl_1stSend();
			try
			{
				rtpTimer.scheduleAtFixedRate(RTP_sendTask, 0, interval);
			}catch(Exception e)
			{
				System.out.println("Exception");
			}
			
			//last_time = System.currentTimeMillis();
		}
		
		public void StopTask()
		{
			rtpTimer.cancel();
			rtpTimer.purge();
			
			System.out.println("Stopped");
			AudioCaptureBuff.clear();
			try {
				AudioInStream.close();
				Audioline.stop();
	            Audioline.flush();
	       	 	Audioline.close();
			} catch (Exception e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		}
    }
    
    
    //------------------------------------
    //Parse Server Response
    //------------------------------------
    private int parseServerResponse() {
        int reply_code = 0;

        try {
            //parse status line and extract the reply_code:
            String StatusLine = RTSPBufferedReader.readLine();
            //System.out.println("RTSP Client - Received from Server:");
            //System.out.println(StatusLine);
          
            StringTokenizer tokens = new StringTokenizer(StatusLine);
            tokens.nextToken(); //skip over the RTSP version
            reply_code = Integer.parseInt(tokens.nextToken());
            
            if (reply_code == 200) {
            	
                while(RTSPBufferedReader.ready())	//Clear all remaining buffer
                {
                	StatusLine = RTSPBufferedReader.readLine();
                	 if(state == ANNOUNCE_OK) 
                	 {
                		 String temp,temp1,temp2;
                		 if(StatusLine.startsWith("Session:"))
                		 {
                			 tokens = new StringTokenizer(StatusLine);
                             temp = tokens.nextToken();
                             RTSPid = tokens.nextToken();
                		 }else if(StatusLine.startsWith("Transport:"))
                		 {
                			 int i = StatusLine.indexOf("server_port=");
                			 if(i == -1) break;
                			 temp = StatusLine.substring(i+12);
                             temp = temp.split(";")[0];
                             i = StatusLine.indexOf("timing_port=");
                             if(i == -1) break;
                             temp1 = StatusLine.substring(i+12);
                             temp1 = temp1.split(";")[0];
                             i = StatusLine.indexOf("control_port=");
                             if(i == -1) break;
                             temp2 = StatusLine.substring(i+13);
                             temp2 = temp2.split(";")[0];
                             try
                             {
                            	RTP_SERV_PORT = Integer.parseInt(temp);
                            	RTCP_SERV_TIME_PORT = Integer.parseInt(temp1);
                            	RTCP_SERV_CTRL_PORT = Integer.parseInt(temp2);
                             }                             
                             catch(Exception e) {}                             
                		 }
                     }else if(state == SETUP_OK)
                     {
                    	 if(StatusLine.startsWith("Audio-Latency:"))
                    	 {
                    		 tokens = new StringTokenizer(StatusLine);
                    		 tokens.nextToken();
                    		 try
                             {
                    			 RTCP_AUDIO_LAT = Integer.parseInt(tokens.nextToken());
                    			 if(RTCP_AUDIO_LAT < 2205)	//@44100 2205 = 50ms
                    				 RTCP_AUDIO_LAT = 2205;
                             }
                             catch(Exception e) {}                    		                     		 
                    	 }
                     }
                }
            }
        } catch(Exception ex) {
            System.out.println("Exception 6: "+ex);
            //System.exit(0);
        }      
        return(reply_code);
    }
    
    //------------------------------------
    //Send RTSP Request
    //------------------------------------

    private void sendRequest(String request_type) {
        try {
            //Use the RTSPBufferedWriter to write to the RTSP socket

        	String local_addr = InetAddress.getLocalHost().getHostAddress();
            if (request_type == "OPTIONS") {
            	 RTSPBufferedWriter.write(request_type + " * RTSP/1.0" + CRLF);
            	 RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF + CRLF);
            }else if(request_type == "ANNOUNCE"){            	
            	String sdp = "v=0" + CRLF + "o=AudioPlayer " + RTP_SESSION  + " 0 IN IP4 " + local_addr + CRLF + "s=Player"+ CRLF + "t=0 0" + CRLF + "m=audio 0 RTP/AVP 96" + CRLF + "a=rtpmap:96 AppleLossless" + CRLF + "a=fmtp:96 " + FRAME_SZ + " 0 16 40 10 14 2 255 0 0 44100" + CRLF + CRLF;
            	RTSPBufferedWriter.write(request_type + " " + "rtsp://" + local_addr + "/"+ RTP_SESSION + " RTSP/1.0" + CRLF);
            	RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
            	RTSPBufferedWriter.write("Content-type: application/sdp" +  CRLF );            	
            	RTSPBufferedWriter.write("Content-Length: " + sdp.length()+ CRLF + CRLF);            	            	
            	RTSPBufferedWriter.write(sdp);
            }
            else if (request_type == "SETUP") {
            	RTSPBufferedWriter.write(request_type  + " rtsp://" + local_addr + "/" +  RTP_SESSION + " RTSP/1.0" + CRLF);
            	RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
                RTSPBufferedWriter.write("Transport: RTP/AVP/UDP;unicast;interleaved=0-1;mode=record;control_port=" + RTCP_CLIENT_CTRL_PORT+";timing_port=" + RTCP_CLIENT_TIME_PORT+ CRLF + CRLF);
            }
            else if (request_type == "TEARDOWN") {
            	RTSPBufferedWriter.write(request_type + " rtsp://" + local_addr + "/" +  RTP_SESSION + " RTSP/1.0" + CRLF);	//" " + "rtsp://" + local_addr + "/" +  RTP_SESSION +
            	RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
            	RTSPBufferedWriter.write("Session: " + RTSPid + CRLF + CRLF);            	
            }
            else if (request_type == "RECORD") {
            	RTSPBufferedWriter.write(request_type + " rtsp://" + local_addr + "/" +  RTP_SESSION + " RTSP/1.0" + CRLF);
            	RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
            	RTSPBufferedWriter.write("Session: " + RTSPid + CRLF);
            	RTSPBufferedWriter.write("Range: npt=0-" + CRLF);
            	RTSPBufferedWriter.write("RTP-Info: seq=" + RTP_PktSeqNo + ";rtptime="+ RTP_TimeStamp +  CRLF + CRLF); 
            }
            else if (request_type == "FLUSH") {
            	RTSPBufferedWriter.write(request_type + " rtsp://" + local_addr + "/" +  RTP_SESSION + " RTSP/1.0" + CRLF);
            	RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
            	RTSPBufferedWriter.write("Session: " + RTSPid + CRLF);
            	RTSPBufferedWriter.write("RTP-Info: seq=" + RTP_PktSeqNo + ";rtptime="+ RTP_TimeStamp +  CRLF + CRLF);    
            }
            
            RTSPBufferedWriter.flush();
        } catch(Exception ex) {
            System.out.println("Exception 7: "+ex);
            //System.exit(0);
        }
    }
    
    private void sendParamRequest(String request_type, String param) {
        try {
            //Use the RTSPBufferedWriter to write to the RTSP socket

        	String local_addr = InetAddress.getLocalHost().getHostAddress();
            if (request_type == "SET_PARAMETER") {
            	RTSPBufferedWriter.write(request_type + " " + "rtsp://" + local_addr + "/" +  RTP_SESSION + " RTSP/1.0" + CRLF);
            	RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
            	RTSPBufferedWriter.write("Session: " + RTSPid + CRLF);
            	RTSPBufferedWriter.write("Content-type: text/parameters" +  CRLF + "Content-Length: " + (param.length() + 2) + CRLF + CRLF );
            	RTSPBufferedWriter.write(param + CRLF);            	
            }
            
            RTSPBufferedWriter.flush();
        } catch(Exception ex) {
            System.out.println("Exception 8: "+ex);
            //System.exit(0);
        }
    } 
}
