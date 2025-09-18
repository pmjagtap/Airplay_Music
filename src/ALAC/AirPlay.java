package ALAC;

import java.awt.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.List;

import javax.jmdns.*;
import javax.swing.*;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class AirPlay {
	public static final String DNSSD_TYPE = "_raop._tcp.local.";
	
	public static final int PORT = 7000;
	protected String hostname;
	protected String name;
	protected int port;

	//AirPlay class
	public AirPlay(Service service) {
		this(service.hostname,service.port,service.name);
	}
	public AirPlay(String hostname) {
		this(hostname,PORT);
	}
	public AirPlay(String hostname, int port) {
		this(hostname,port,hostname);
	}
	public AirPlay(String hostname, int port, String name) {
		this.hostname = hostname;
		this.port = port;
		this.name = name;
	}

	//Bonjour classes
	public static class Service {
		public String name;
		public String hostname;
		public int port;
		
		public Service(String hostname) {
			this(hostname,PORT);
		}
		public Service(String hostname, int port) {
			this(hostname,port,hostname);
		}
		
		public Service(String hostname, int port, String name) {
			this.hostname = hostname;
			this.port = port;
			this.name = name;
		}
	}
	
	protected static Service[] formatSearch(ServiceInfo[] services) throws IOException {
    int k = 0;
		for (int i = 0; i < services.length; i++) {
			ServiceInfo service = services[i];
			Inet4Address[] addresses = service.getInet4Addresses();
      if(addresses.length > 0) {
        k++;
      }
    }
		Service[] results = new Service[k];
    int n = 0;
		for (int i = 0; i < k; i++) {
			ServiceInfo service = services[i];
			Inet4Address[] addresses = service.getInet4Addresses();
      if(addresses.length > 0) {
        results[n++] = new Service(addresses[0].getHostAddress(), service.getPort(), service.getName());
      }
		}
		return results;
	}
	public static java.util.List<Service> search() throws IOException {
		return search(1000);
	}
	
	/**
	 * List all valid inet addresses of this machine
	 * will include IPv4 and IPv6 addresses
	 * @return list of inetaddresses
	 */
	public static java.util.List<InetAddress> listNetworkAddresses(){
		ArrayList<InetAddress> validAddresses = new ArrayList<InetAddress>();
		
		Enumeration<NetworkInterface> netInter;
		try {
			netInter = NetworkInterface.getNetworkInterfaces();

			while (netInter.hasMoreElements()) {
				NetworkInterface ni = netInter.nextElement();
				
					for (InetAddress iaddress : Collections.list(ni
							.getInetAddresses())) {
						if(iaddress.isLoopbackAddress()){
							continue;
						}						
						validAddresses.add(iaddress);
					}
			}
		} catch (IOException e) {
			e.printStackTrace();
		}
		return validAddresses;
	}
		
	
	/**
	 * Search for existing apple tv services on all network interfaces
	 * @param timeout for each interface query
	 * @return list of available services
	 * @throws IOException
	 */
	public static java.util.List<Service> search(int timeout) throws IOException {
		java.util.List<InetAddress> networkAddresses = listNetworkAddresses();
		
		java.util.List<Service> availableServices = new ArrayList<AirPlay.Service>();
		
		//iterate over all existing addresses and search for apple tv devices
		for(InetAddress address:networkAddresses){
			if(address instanceof Inet6Address)
				continue;
			final JmDNS jmdns = JmDNS.create(address);
			Service[] tmpResults = formatSearch(jmdns.list(DNSSD_TYPE, timeout));
			for(Service service:tmpResults){
				if(!availableServices.contains(service)){
					availableServices.add(service);
				}
			}			
			jmdns.close();
		}		
		return availableServices;
	}

	private static JFrame frame;
	private static Choice device_list;
	private static JSlider vol_slider;
	private static Button btn_connect;
	private static Button btn_search;
	private static JLabel VolLabel = new JLabel();
	private static JSlider latency_slider;
	private static JLabel LatLabel = new JLabel();
	private static java.util.List<AirPlay.Service> FoundServices = null;
	private static Component verticalStrut;
	private static Component verticalStrut_1;
	
	private static Player play = null;
	private static List <String> AirPlayDevList = new ArrayList<String>(); 
	public static void main(String[] args) {
		
		play = new Player();
		
		frame = new JFrame();
		frame.setBounds(100, 100, 450, 300);
		frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		GridBagLayout gridBagLayout = new GridBagLayout();
		gridBagLayout.columnWidths = new int[]{300, 100, 0};
		gridBagLayout.rowHeights = new int[]{20, 0, 0, 0, 0, 0, 0, 0, 0, 0};
		gridBagLayout.columnWeights = new double[]{0.0, 0.0, Double.MIN_VALUE};
		gridBagLayout.rowWeights = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, Double.MIN_VALUE};
		frame.getContentPane().setLayout(gridBagLayout);		
		frame.addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) {
            	try
            	{
                	if(play.RTSPsocket.isConnected())
                		play.RTSPsocket.close();
            	}catch(Exception e1)
            	{}
                System.exit(0);
            }
        });
		
		device_list = new Choice();
		GridBagConstraints gbc_device_list = new GridBagConstraints();
		gbc_device_list.fill = GridBagConstraints.HORIZONTAL;
		gbc_device_list.gridwidth = 2;
		gbc_device_list.insets = new Insets(0, 0, 5, 0);
		gbc_device_list.anchor = GridBagConstraints.NORTH;
		gbc_device_list.gridx = 0;
		gbc_device_list.gridy = 0;
		frame.getContentPane().add(device_list, gbc_device_list);
		
		verticalStrut = Box.createVerticalStrut(20);
		GridBagConstraints gbc_verticalStrut = new GridBagConstraints();
		gbc_verticalStrut.insets = new Insets(0, 0, 5, 5);
		gbc_verticalStrut.gridx = 0;
		gbc_verticalStrut.gridy = 1;
		frame.getContentPane().add(verticalStrut, gbc_verticalStrut);
		
		vol_slider = new JSlider(-30,0,-15);
		vol_slider.setMajorTickSpacing(10);
		vol_slider.setMinorTickSpacing(2);
		vol_slider.setPaintTicks(true);
		vol_slider.addChangeListener(new ChangeListener() {
			@Override
			public void stateChanged(ChangeEvent e) {
				JSlider slider = (JSlider)e.getSource();
				if(slider.getValueIsAdjusting()) return;
				if(btn_connect.getLabel() == "Disconnect")
				{
					int i = slider.getValue();
					play.SetVolume(i);
					i+=30; i*= 3.33;					
					VolLabel.setText("Vol " + String.valueOf(i));
				}
			}
		});
		GridBagConstraints gbc_slider = new GridBagConstraints();
		gbc_slider.insets = new Insets(0, 0, 5, 5);
		gbc_slider.anchor = GridBagConstraints.WEST;
		gbc_slider.gridx = 0;
		gbc_slider.gridy = 2;
		frame.getContentPane().add(vol_slider, gbc_slider);
		
		latency_slider = new JSlider(100,2000,100);
		latency_slider.setMajorTickSpacing(500);
		latency_slider.setPaintLabels(true);
		latency_slider.setPaintTicks(true);
		latency_slider.addChangeListener(new ChangeListener() {
			@Override
			public void stateChanged(ChangeEvent e) {
				JSlider slider = (JSlider)e.getSource();
				if(slider.getValueIsAdjusting()) return;
				if(btn_connect.getLabel() == "Disconnect")
				{
					int i = slider.getValue();
					play.SetLatency(i);				
					LatLabel.setText("Lat " + String.valueOf(i));
				}
			}
		});
		GridBagConstraints gbc_lat_slider = new GridBagConstraints();
		gbc_lat_slider.insets = new Insets(0, 0, 0, 0);
		gbc_lat_slider.anchor = GridBagConstraints.WEST;
		gbc_lat_slider.fill = GridBagConstraints.HORIZONTAL;
		gbc_lat_slider.gridx = 0;
		gbc_lat_slider.gridy = 5;
		frame.getContentPane().add(latency_slider, gbc_lat_slider);
		
		VolLabel.setText("Vol");
		GridBagConstraints gbc_VolLabel = new GridBagConstraints();
		gbc_VolLabel.insets = new Insets(5, 5, 0, 0);
		gbc_VolLabel.anchor = GridBagConstraints.WEST;
		gbc_VolLabel.gridx = 0;
		gbc_VolLabel.gridy = 3;
		frame.getContentPane().add(VolLabel, gbc_VolLabel);
		
		LatLabel.setText("Lat");
		GridBagConstraints gbc_LatLabel = new GridBagConstraints();
		gbc_LatLabel.insets = new Insets(5, 5, 0, 0);
		gbc_LatLabel.anchor = GridBagConstraints.WEST;
		gbc_LatLabel.gridx = 0;
		gbc_LatLabel.gridy = 6;
		frame.getContentPane().add(LatLabel, gbc_LatLabel);
		
		
		
		btn_connect = new Button("Connect");
		btn_connect.addMouseListener(new MouseAdapter() {
			public void mouseReleased(MouseEvent e) {
				
				if(btn_connect.getLabel()== "Connect")
				{
					if(device_list.getItemCount() > 0)
					{
						String str = AirPlayDevList.get(device_list.getSelectedIndex());
						String[] arr = str.split(",");
						int result = play.ConnectAirplay(arr[0], arr[1]);
						if(result == 0)
						{
							btn_connect.setLabel("Disconnect");
							SetGUI_En(false,true);
						}else
							JOptionPane.showMessageDialog(frame, "Error connecting..");
					}
				}else
				{
					play.ConnectAirplay("", "0");
					SetGUI_En(true,true);
					btn_connect.setLabel("Connect");
				}
			}
		});
		GridBagConstraints gbc_btn_connect = new GridBagConstraints();
		gbc_btn_connect.fill = GridBagConstraints.HORIZONTAL;
		gbc_btn_connect.insets = new Insets(0, 0, 5, 0);
		gbc_btn_connect.gridx = 1;
		gbc_btn_connect.gridy = 2;
		frame.getContentPane().add(btn_connect, gbc_btn_connect);
		
		btn_search = new Button("Search");
		btn_search.addMouseListener(new MouseAdapter() {
			public void mouseReleased(MouseEvent e) {
				try
				{
					device_list.removeAll();
					AirPlayDevList.clear();
					if(FoundServices != null)
						FoundServices.clear();
					java.util.List<AirPlay.Service> services = AirPlay.search(1000);
					if (!services.isEmpty())
					{
						int count = 0, index;
						String name;
						for (int i = 0; i < services.size(); i++) {
							if(services.get(i) == null)
								services.remove(i);
							else
								count++;
						}
						for (int i = 0; i < services.size(); i++) {
							if(services.get(i) != null)
							{
								name = services.get(i).name;
								index = name.indexOf("@")+1;
								name = name.substring(index);
								device_list.add(name + " (" + services.get(i).hostname + ")");
								AirPlayDevList.add(services.get(i).hostname + "," + services.get(i).port);
							}
						}
						if(count !=0 )
						{
							if(FoundServices == null)
								FoundServices =  new ArrayList<AirPlay.Service>();  
							FoundServices.addAll(services);
							new AirPlay(FoundServices.get(0));
							SetGUI_En(true , true);
						}else
							SetGUI_En(true, false);
					}
				}catch (Exception e1) {
					e1.printStackTrace();
				}
			}
		});
		
		verticalStrut_1 = Box.createVerticalStrut(20);
		GridBagConstraints gbc_verticalStrut_1 = new GridBagConstraints();
		gbc_verticalStrut_1.insets = new Insets(0, 0, 5, 5);
		gbc_verticalStrut_1.gridx = 0;
		gbc_verticalStrut_1.gridy = 3;
		frame.getContentPane().add(verticalStrut_1, gbc_verticalStrut_1);
		GridBagConstraints gbc_btn_search = new GridBagConstraints();
		gbc_btn_search.fill = GridBagConstraints.HORIZONTAL;
		gbc_btn_search.insets = new Insets(0, 0, 5, 0);
		gbc_btn_search.gridx = 1;
		gbc_btn_search.gridy = 4;
		frame.getContentPane().add(btn_search, gbc_btn_search);		
		frame.setVisible(true);		
		
		SetGUI_En(true, false);
		
		AirPlayDevList.add("192.168.1.15,1024");
		device_list.add("192.168.1.15,1024");
		SetGUI_En(true,true);
	}
	
	 static void SetGUI_En(boolean IsSearchEn, boolean IsConnEn)
	{
		btn_connect.setEnabled(IsConnEn);
		vol_slider.setEnabled(IsConnEn);
		device_list.setEnabled(IsConnEn);
		btn_search.setEnabled(IsSearchEn);
		latency_slider.setEnabled(IsConnEn);
	}

}
