package com.example.flashlight;
// Unmodified encoding methods from the original Java application.
public class LegacyJavaReference {
    public String getinBin(int id){
        String inbin;
        StringBuilder temp=new StringBuilder();
        while (id>0){
            temp.append(id%2);
            id=id/2;
        }
        for(int i=temp.length();i<8;i++){
            temp.append("0");
        }
        inbin=temp.toString();
        return inbin;
    }

    //Получаем бинарную строку из массива конфига.

    public String getConfigBin(int[] config){
        String bin= "";
        int checkSum=4;
        int j=1;
        int k=0;
        StringBuilder temp=new StringBuilder();
        temp.append("0 0000 0000 110 0010 0000 110 ");
        switch (config[0]){
            case(0):
                temp.append("0000 0000 110 0000 0000 110");
                break;
            case(1):
                temp.append("0000 1100 110 0000 0000 110");
                checkSum=checkSum+48;
                break;
            case(2):
                temp.append("0000 0100 110 0000 0000 110");
                checkSum=checkSum+32;
                break;
            case(3):
                temp.append("0000 1000 110 0000 0000 110");
                checkSum=checkSum+16;
                break;
        }
        for(int i=1;i<10;i++){
            temp.append(getinBin(config[i]));
            temp.append(" 110 ");
            checkSum=checkSum+config[i];
            }
        for(int i=10;i<14;i++){
            temp.append(config[i]);
            k=k+config[i]*j;
            j=j*2;
        }

        temp.append("1000 110 ");
        for(int i=14;i<16;i++){
            temp.append(getinBin(config[i]));
            temp.append(" 110 ");
            checkSum=checkSum+config[i];
        }

        checkSum=checkSum+k+16;
        checkSum=256-checkSum%256;
        temp.append(getinBin(checkSum));
        bin=temp.toString();
        return bin;
    }


}
