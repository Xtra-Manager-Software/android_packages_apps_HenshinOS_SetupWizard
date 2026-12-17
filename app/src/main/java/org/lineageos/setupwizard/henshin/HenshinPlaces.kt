/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

/**
 * Roughly the middle of every region, as latitude and longitude in degrees. Both this and the land
 * in henshin_land.png were made from Natural Earth, which is in the public domain.
 */
internal object HenshinPlaces {
    class Place(val latitude: Float, val longitude: Float)

    private val places by lazy {
        TABLE.split(';').associate { entry ->
            val (latitude, longitude) = entry.substring(2).split(',')
            entry.substring(0, 2) to Place(latitude.toFloat(), longitude.toFloat())
        }
    }

    /** Null for a region that is not a place, such as the world. */
    fun of(country: String): Place? = places[country]

    private const val TABLE =
        "AC-8,-14;AD43,2;AE23,55;AF34,66;AG17,-62;AI18,-63;AL41,20;AM40,45;AO-12,18;AQ-80,36;" +
            "AR-34,-64;AS-14,-171;AT48,14;AU-25,134;AW13,-70;AX60,20;AZ40,47;BA44,18;BB13,-60;" +
            "BD24,90;BE51,5;BF13,-1;BG43,25;BH26,51;BI-3,30;BJ10,2;BL18,-63;BM32,-65;BN4,115;" +
            "BO-17,-65;BQ12,-68;BR-12,-50;BS26,-77;BT28,90;BW-22,24;BY54,28;BZ17,-89;CA57,-100;" +
            "CC-12,97;CD-2,23;CF7,21;CG0,16;CH47,7;CI7,-6;CK-21,-160;CL-33,-71;CM5,12;CN32,106;" +
            "CO3,-73;CR10,-84;CU21,-78;CV15,-24;CW12,-69;CX-10,106;CY35,33;CZ50,15;DE51,10;" +
            "DG-7,72;DJ12,42;DK56,9;DM15,-61;DO19,-71;DZ27,3;EA36,-5;EC-1,-78;EE59,26;EG26,29;" +
            "EH24,-13;ER16,38;ES40,-4;ET8,39;FI63,27;FJ-18,178;FK-52,-59;FM7,158;FO62,-7;FR47,2;" +
            "GA0,12;GB54,-2;GD12,-62;GE42,44;GF4,-53;GG49,-3;GH8,-1;GI36,-5;GL74,-39;GM14,-15;" +
            "GN11,-10;GP16,-62;GQ2,9;GR39,22;GS-56,-31;GT15,-90;GU13,145;GW12,-15;GY5,-59;" +
            "HK22,114;HN15,-87;HR46,16;HT19,-72;HU47,19;IC28,-16;ID-3,114;IE53,-8;IL31,35;" +
            "IM54,-5;IN23,79;IO-6,71;IQ33,43;IR32,55;IS65,-19;IT45,11;JE49,-2;JM18,-77;JO31,36;" +
            "JP36,138;KE1,38;KG42,75;KH13,105;KI2,-157;KM-12,43;KN17,-63;KP40,126;KR36,128;" +
            "KW29,47;KY19,-81;KZ49,69;LA19,103;LB34,36;LC14,-61;LI47,10;LK8,81;LR6,-9;LS-29,28;" +
            "LT55,24;LU50,6;LV57,25;LY27,18;MA32,-7;MC44,7;MD47,28;ME43,19;MF18,-63;MG-19,47;" +
            "MH7,171;MK42,22;ML19,-2;MM22,96;MN46,104;MO22,114;MP15,146;MQ15,-61;MR20,-10;" +
            "MS17,-62;MT36,14;MU-20,58;MV4,74;MW-13,34;MX24,-102;MY3,114;MZ-14,38;NA-21,17;" +
            "NC-21,165;NE17,10;NF-29,168;NG9,8;NI13,-85;NL52,6;NO62,9;NP28,84;NR-1,167;" +
            "NU-19,-170;NZ-41,174;OM22,57;PA9,-80;PE-13,-73;PF-18,-149;PG-6,144;PH11,122;" +
            "PK29,69;PL52,19;PM47,-56;PN-24,-128;PR18,-66;PS32,35;PT40,-8;PW8,135;PY-22,-60;" +
            "QA25,51;RE-21,56;RO46,25;RS44,21;RU60,70;RW-2,30;SA24,45;SB-8,159;SC-5,55;SD16,29;" +
            "SE62,16;SG1,104;SH-16,-6;SI46,15;SJ78,16;SK49,19;SL9,-12;SM44,12;SN15,-15;SO4,45;" +
            "SR4,-56;SS7,30;ST1,7;SV14,-89;SX18,-63;SY35,38;SZ-27,31;TC22,-72;TD15,19;TG9,1;" +
            "TH15,101;TJ38,73;TK-9,-172;TL-9,126;TM40,59;TN34,9;TO-21,-175;TR39,35;TT11,-61;" +
            "TV-9,179;TW24,121;TZ-6,35;UA50,32;UG2,33;US39,-98;UY-33,-56;UZ42,64;VA42,12;" +
            "VC13,-61;VE7,-65;VG18,-65;VI18,-65;VN16,107;VU-15,167;WF-14,-178;WS-14,-172;" +
            "XK43,21;YE15,46;YT-13,45;ZA-30,24;ZM-15,26;ZW-19,30"
}
