package io.vtm.tile

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Shared teal accent with neutral surfaces; selected cards have matching foregrounds. */
fun workspaceColors(dark:Boolean)=if(dark) darkColorScheme(
    primary=Color(0xFF8DDAC6),onPrimary=Color(0xFF00382D),primaryContainer=Color(0xFF005142),onPrimaryContainer=Color(0xFFA9EFDC),
    secondary=Color(0xFFACCFC0),secondaryContainer=Color(0xFF334D43),onSecondaryContainer=Color(0xFFC8EBDD),
    background=Color(0xFF101613),surface=Color(0xFF101613),surfaceContainerLow=Color(0xFF171F1A),surfaceContainer=Color(0xFF1D2620),
    onSurface=Color(0xFFDEE7E0),onSurfaceVariant=Color(0xFFBECBC1),outlineVariant=Color(0xFF3F4D43)
) else lightColorScheme(
    primary=Color(0xFF006B57),onPrimary=Color.White,primaryContainer=Color(0xFFA4F3DC),onPrimaryContainer=Color(0xFF002019),
    secondary=Color(0xFF4B635B),secondaryContainer=Color(0xFFCDE8DD),onSecondaryContainer=Color(0xFF072017),
    background=Color(0xFFF8FAF9),surface=Color(0xFFF8FAF9),surfaceContainerLow=Color(0xFFF0F5F2),surfaceContainer=Color(0xFFEAF0EC),
    onSurface=Color(0xFF17211D),onSurfaceVariant=Color(0xFF45534B),outlineVariant=Color(0xFFC2CEC7)
)
