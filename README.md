
**Feature**

* Java based Airplay audio sreaming client app for PC.
* Stereo 16bit audio @44100 Hz
* Audio volume control for remote speaker/server
* Audio latency control

<img width="450" height="300" alt="image" src="https://github.com/user-attachments/assets/4d6f9777-3039-4b5b-8630-f27be28e8ba6" />


**Description**

This is working example of java based 'Airplay music streaming client app' complied after tracing network packets of Itune/Other_Working_Apps and assimilating various online un-official airplay documentation to play music on old airplay speaker.

It uses [ALAC codec](https://github.com/macosforge/alac) with JNI interface for java app that emulates airplay audio protocol. lib/ALACEncoder.dll is compiled using this source.

**Installation/Run**

Clone project and compile using Eclipse to produce jar binary 
Or
Download files from build folder and run batch file

**Links**

* [ALAC Codec](https://github.com/macosforge/alac)
* [Other airplay implementation](https://github.com/openairplay/open-airplay)
* [Airplay protocol_1](https://openairplay.github.io/airplay-spec/introduction.html) [Airplay protocol1_2](http://nto.github.io/AirPlay.html)
* [RFC2326](https://www.ietf.org/rfc/rfc2326.txt)
