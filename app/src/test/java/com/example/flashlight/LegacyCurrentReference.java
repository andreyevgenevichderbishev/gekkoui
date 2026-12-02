package com.example.flashlight;
// Original Java converter kept as a regression reference.
public class LegacyCurrentReference {
public int ltc(int level){
        int current;
        int[] lut =new int[]{0,2,4,6,8,10,13,16,19,23,28,33,38,
                45,52,59,68,78,89,102,116,131,149,169,191,216,
                244,275,311,350,395,445,502,565,637,717,807,
                909,1024,1153,1299,1464,1650,1860,2098,2368,
                2674,3022,3418,3871,4389,4983,5670,6466,
                7395,8490,9797,11383,13365,15965,19786};
        if(level % 2 == 0){current= 11000*(lut[level/2]+12)/65536;}
        else current= 5500*((lut[level/2]+12)+(lut[level/2+1]+12))/65536;
        return current;
    }
}