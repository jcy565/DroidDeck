package com.droiddeck.launcher.files

// SHA-256 from official BepInEx_win_x64_5.4.23.6.zip and XUnity.AutoTranslator-BepInEx-5.6.4.zip.
internal object UnityPins {
    val loader = mapOf(
        "doorstop_config.ini" to "4d5c6dfa0f771c6a5b1b0c559aca0bd0ece7d08b08fff894708dc3b73ce73cfc",
        "winhttp.dll" to "0f39399eba05dea9419781187ae2a6b0555afcdf1859f1319b6213be7729013b",
        "BepInEx/core/0Harmony.dll" to "1a21cc03424fc82c3dd1346905d16494536b9595ae4162228d99fb7c285c1031",
        "BepInEx/core/0Harmony20.dll" to "ee65b412b40ead89b1f27f8165e914af6783f5db49d2ef7ca0e6de4aca8f283f",
        "BepInEx/core/BepInEx.dll" to "780f175821781c14fdc349bf214603b7bab594ac556aecb1f6679b80248133f0",
        "BepInEx/core/BepInEx.Harmony.dll" to "b937e529616bb27a0fa05162a710fea79c82da126e15fec34811040c0416c4fe",
        "BepInEx/core/BepInEx.Preloader.dll" to "80abc22c8d77622f1af422686749f572a8ee6606b922b8346fe110c0f628817c",
        "BepInEx/core/HarmonyXInterop.dll" to "eafc025f3acf7ecd9fdc18c2309885f3feb452415d75a4f0fa058d993049b688",
        "BepInEx/core/Mono.Cecil.dll" to "7ae470288fff4a402899c254d0a76cefef55877f5c54f96e83c797cc5bb6e2f6",
        "BepInEx/core/Mono.Cecil.Mdb.dll" to "5896d1898f616701fff18f3b2c71e6b844d2390ef9f41e1c5fccce8cb27c698e",
        "BepInEx/core/Mono.Cecil.Pdb.dll" to "174db44a067f58561510af746f3caeb032037762c57a31c8d9ee32db25174984",
        "BepInEx/core/Mono.Cecil.Rocks.dll" to "54ac539fb5ddc8b44c0e9acd0fcb7324f89d1a072edf8ebc1b06dd691e3d3927",
        "BepInEx/core/MonoMod.RuntimeDetour.dll" to "40e49bb314391cd7bddc2644f8553eeba92c194b940836b103df16955c464e0c",
        "BepInEx/core/MonoMod.Utils.dll" to "9d1495f147ac93c4f81f84538c1a326e8f8a6aefc78d6289d798f3ce1162c5e9",
    )
    val distribution = loader + mapOf(
        ".doorstop_version" to "aab86e1db7618ee7d82b374862d73b7494e0267fa201410012a775de66f5eaba",
        "changelog.txt" to "27280de198d9aa0f081b2d6863c289f81e009505a832b957bf6b58dddc652bea",
        "BepInEx/core/0Harmony.xml" to "d1f02fc3ada3a13da307de421225bfe56ebe24064370980979391c4be021672f",
        "BepInEx/core/BepInEx.Harmony.xml" to "a04fedf08f7c81f5d01aba6f2840a7ffce50b79bbd24587d8dbe69ab73971d29",
        "BepInEx/core/BepInEx.Preloader.xml" to "750278b44f796f71935ffe4cfe0fda30f943d46ea7057d1d392b1035e6363b53",
        "BepInEx/core/BepInEx.xml" to "7ba2266061b9f8a9f146218a312bfdd0d7f2b53a99a7e66c957215c6b66ca0d7",
        "BepInEx/core/MonoMod.RuntimeDetour.xml" to "54887808960d156550b37d602d08847607aa9e908d039f2765fb0b5e79394aa4",
        "BepInEx/core/MonoMod.Utils.xml" to "0577b362023a3432d6e8d7934c5eddc3e08fdbb19e191af083e341562c5ede38",
    )
    const val GOOGLE = "BepInEx/plugins/XUnity.AutoTranslator/Translators/GoogleTranslate.dll"
    val plugin = mapOf(
        GOOGLE to "7dd4d4a900ebf4a272671fa86af239ea527e08d89300b951f3fafe0a41a8c044",
        "BepInEx/core/XUnity.Common.dll" to "7343a7ec598731202bdeefaaab7e8a317ffb510d8a951ea6542ae0b5d6a5db59",
        "BepInEx/plugins/XUnity.AutoTranslator/ExIni.dll" to "c073db2220667e6bbbfff64e13ed4f7e744af4b554c408f13ea80bfdffd859d0",
        "BepInEx/plugins/XUnity.AutoTranslator/XUnity.AutoTranslator.Plugin.BepInEx.dll" to "aebf6f3b4a8a7aac991b557f46d1a4f14ec26406509cf7efbcedd134c86fe5d6",
        "BepInEx/plugins/XUnity.AutoTranslator/XUnity.AutoTranslator.Plugin.Core.dll" to "38439539ee93fac24660be41dd3ac6235e04fd550db48be071918eabbdf909ab",
        "BepInEx/plugins/XUnity.AutoTranslator/XUnity.AutoTranslator.Plugin.ExtProtocol.dll" to "0034f40397739bbb2e1f0909754241b75a4d81cb11db5b97a2dc7240ba254457",
        "BepInEx/plugins/XUnity.ResourceRedirector/XUnity.ResourceRedirector.BepInEx.dll" to "bd9afe6fe69042e2ebf330378ed79117c6396dc10617aa5b292135cd001fea8c",
        "BepInEx/plugins/XUnity.ResourceRedirector/XUnity.ResourceRedirector.dll" to "4d4acff8d64153cf605747e71a2ccbe2b9731d00009ff61a83155edb7e37a108",
    )
}
