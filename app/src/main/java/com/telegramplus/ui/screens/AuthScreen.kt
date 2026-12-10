package com.telegramplus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.ui.components.TelegramTvLogo
import com.telegramplus.ui.theme.DisplayFontFamily
import com.telegramplus.ui.theme.TvBrandBlue

@Composable
fun AuthScreen(
    isBusy: Boolean,
    authError: String?,
    onClearError: () -> Unit,
    onSignInWithEmail: (email: String, password: String) -> Unit,
    onRegisterWithEmail: (email: String, password: String) -> Unit,
    onQuickSignInWithEmail: (email: String) -> Unit,
    onForgotPassword: (email: String, onSent: () -> Unit) -> Unit,
    onContinueWithGoogle: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Giriş yap, 1 = Kaydol
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var resetSentNotice by remember { mutableStateOf<String?>(null) }
    var emailFocused by remember { mutableStateOf(false) }
    var passwordFocused by remember { mutableStateOf(false) }

    val submitForm = {
        focusManager.clearFocus()
        onClearError()
        resetSentNotice = null
        if (selectedTab == 0) {
            onSignInWithEmail(email, password)
        } else {
            onRegisterWithEmail(email, password)
        }
    }

    Surface(
        color = Color(0xFF000000),
        modifier = Modifier
            .fillMaxSize()
            .testTag("auth_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF091424), Color(0xFF000000)),
                        center = Offset(540f, 180f),
                        radius = 1250f
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Brand Logo: Telegram [TV] +
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    TelegramTvLogo(fontSize = 25.sp)
                    Text(
                        text = "+",
                        color = TvBrandBlue,
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = "Film ve dizi arşivin, tek yerde.",
                    color = Color(0xFF8C9BAE),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(26.dp))

                // Pill Tab Switcher: Giriş yap / Kaydol
                Surface(
                    color = Color(0xFF0A111C),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, Color(0xFF1D2838)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("Giriş Yap", "Kaydol").forEachIndexed { idx, label ->
                            val selected = selectedTab == idx
                            Surface(
                                onClick = {
                                    selectedTab = idx
                                    onClearError()
                                    resetSentNotice = null
                                },
                                enabled = !isBusy,
                                color = if (selected) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .testTag(if (idx == 0) "auth_tab_login" else "auth_tab_register")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        color = if (selected) Color(0xFF080D16) else Color(0xFF8B99AC),
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(26.dp))

                // Headline & Subtitle
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = if (selectedTab == 0) "Tekrar hoş geldin" else "Hesap oluştur",
                        color = Color.White,
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (selectedTab == 0) {
                            "Listene ve izleme arşivine devam etmek için giriş yap."
                        } else {
                            "Listeni, eklentilerini ve izleme geçmişini bulutta güvenle sakla."
                        },
                        color = Color(0xFF8C9BAE),
                        fontSize = 14.sp
                    )
                }

                Spacer(Modifier.height(22.dp))

                // E-posta Input
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "E-posta",
                        color = Color(0xFFBCC6D4),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    AuthInputBox(
                        value = email,
                        onValueChange = {
                            email = it
                            if (authError != null) onClearError()
                            if (resetSentNotice != null) resetSentNotice = null
                        },
                        placeholder = "ornek@mail.com",
                        isFocused = emailFocused,
                        onFocusChanged = { emailFocused = it },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        modifier = Modifier.testTag("auth_email_input")
                    )
                }

                Spacer(Modifier.height(16.dp))

                // Şifre Input + Göster / Gizle
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Şifre",
                        color = Color(0xFFBCC6D4),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    AuthInputBox(
                        value = password,
                        onValueChange = {
                            password = it
                            if (authError != null) onClearError()
                        },
                        placeholder = "En az 6 karakter",
                        isFocused = passwordFocused,
                        onFocusChanged = { passwordFocused = it },
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { submitForm() }
                        ),
                        trailingContent = {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { passwordVisible = !passwordVisible }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (passwordVisible) "Gizle" else "Göster",
                                    color = TvBrandBlue,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("auth_toggle_password_visibility")
                                )
                            }
                        },
                        modifier = Modifier.testTag("auth_password_input")
                    )
                }

                // Forgot password link (Login tab)
                if (selectedTab == 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isBusy) {
                                    onClearError()
                                    resetSentNotice = null
                                    onForgotPassword(email) {
                                        resetSentNotice = "Şifre sıfırlama bağlantısı ${email.trim()} adresine gönderildi."
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                                .testTag("auth_forgot_password_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Şifremi unuttum",
                                color = TvBrandBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(16.dp))
                }

                // Error / Reset notice banners
                AnimatedVisibility(visible = !authError.isNullOrBlank()) {
                    Surface(
                        color = Color(0x28EF4444),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x66EF4444)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 10.dp)
                            .testTag("auth_error_banner")
                    ) {
                        Text(
                            text = authError.orEmpty(),
                            color = Color(0xFFFCA5A5),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = !resetSentNotice.isNullOrBlank()) {
                    Surface(
                        color = Color(0x2210B981),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x6610B981)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 10.dp)
                    ) {
                        Text(
                            text = resetSentNotice.orEmpty(),
                            color = Color(0xFF6EE7B7),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Primary Blue Pill Button
                Button(
                    onClick = submitForm,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TvBrandBlue,
                        contentColor = Color(0xFF050A14),
                        disabledContainerColor = TvBrandBlue.copy(alpha = 0.6f),
                        disabledContentColor = Color(0xFF050A14)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .shadow(
                            elevation = 18.dp,
                            shape = RoundedCornerShape(999.dp),
                            ambientColor = TvBrandBlue.copy(alpha = 0.45f),
                            spotColor = TvBrandBlue.copy(alpha = 0.55f)
                        )
                        .testTag("auth_submit_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            color = Color(0xFF050A14),
                            strokeWidth = 2.2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text(
                            text = if (selectedTab == 0) "Giriş Yap" else "Kaydol",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // One-tap Quick Email Sign-In Button
                OutlinedButton(
                    onClick = {
                        focusManager.clearFocus()
                        onClearError()
                        resetSentNotice = null
                        onQuickSignInWithEmail(email)
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFF0B1422),
                        contentColor = TvBrandBlue,
                        disabledContainerColor = Color(0xFF0B1422).copy(alpha = 0.6f),
                        disabledContentColor = TvBrandBlue.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("auth_quick_email_button")
                ) {
                    Text(
                        text = "E-posta ile Hızlı Giriş",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(Modifier.height(20.dp))

                // Divider: — ya da —
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(
                        modifier = Modifier.weight(1f),
                        color = Color(0xFF1D2736)
                    )
                    Text(
                        text = "ya da",
                        color = Color(0xFF7D8C9F),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    HorizontalDivider(
                        modifier = Modifier.weight(1f),
                        color = Color(0xFF1D2736)
                    )
                }

                Spacer(Modifier.height(20.dp))

                // White Pill Google Button
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onClearError()
                        resetSentNotice = null
                        onContinueWithGoogle()
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF0F172A),
                        disabledContainerColor = Color.White.copy(alpha = 0.7f),
                        disabledContentColor = Color(0xFF0F172A)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("auth_google_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        GoogleColorGIcon(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Google ile Giriş Yap",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0F172A)
                        )
                    }
                }

                Spacer(Modifier.weight(1f, fill = true))
                Spacer(Modifier.height(24.dp))

                Text(
                    text = "E-posta ile hızlı giriş yaptığında yalnızca e-posta adresinle doğrudan Ayarlar > Hesap oturumun açılır.",
                    color = Color(0xFF6B7B90),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun AuthInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isFocused: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val borderColor = if (isFocused) TvBrandBlue else Color(0xFF1E293B)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0D1420))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = if (trailingContent != null) 8.dp else 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = Color(0xFF5D6B7E),
                    fontSize = 15.sp
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal
                ),
                cursorBrush = SolidColor(TvBrandBlue),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { onFocusChanged(it.isFocused) }
            )
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

@Composable
private fun GoogleColorGIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.19f
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)

        // Red (top-left to top-right)
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -140f,
            sweepAngle = 98f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Yellow (left)
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 140f,
            sweepAngle = 82f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Green (bottom)
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 42f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue (right bottom curve)
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 50f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue crossbar
        val midY = size.height / 2f
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.50f, midY),
            end = Offset(size.width - inset * 0.45f, midY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}
