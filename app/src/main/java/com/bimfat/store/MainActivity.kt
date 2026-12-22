package com.bimfat.store

import android.os.Bundle
import android.content.Intent
import android.provider.ContactsContract
import android.view.HapticFeedbackConstants
import android.view.SoundEffectConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bimfat.store.data.AppDatabase
import com.bimfat.store.data.TransactionDao
import com.bimfat.store.data.TransactionEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Blue = Color(0xFF173B57)
private val Red = Color(0xFFE53945)
private val Green = Color(0xFF00A884)
private val Gold = Color(0xFFFFB800)
private val rupiah = NumberFormat.getCurrencyInstance(Locale("id", "ID")).apply { maximumFractionDigits = 0 }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).transactionDao()
        setContent {
            val vm: StoreViewModel = viewModel(factory = StoreViewModel.Factory(dao))
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, secondary = Gold)) {
                StoreScreen(vm)
            }
        }
    }
}

class StoreViewModel(private val dao: TransactionDao) : ViewModel() {
    val transactions = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun add(name: String, phone: String, type: String, amount: Long, note: String, dueAt: Long) {
        if (name.isBlank() || amount <= 0) return
        viewModelScope.launch {
            dao.insert(TransactionEntity(UUID.randomUUID().toString(), name.trim(), type, amount, note.trim(),
                System.currentTimeMillis(), phone.trim(), dueAt))
        }
    }
    class Factory(private val dao: TransactionDao) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = StoreViewModel(dao) as T
    }
}

private data class CustomerSummary(val name: String, val phone: String, val balance: Long, val rows: List<TransactionEntity>)

@Composable
fun StoreScreen(vm: StoreViewModel) {
    val rows by vm.transactions.collectAsStateWithLifecycle()
    val customers = remember(rows) {
        rows.groupBy { it.customerName.trim() }.map { (name, list) ->
            CustomerSummary(name, list.firstOrNull { it.customerPhone.isNotBlank() }?.customerPhone.orEmpty(),
                list.sumOf { if (it.type == "GIVEN") it.amount else -it.amount }, list.sortedByDescending { it.createdAt })
        }.sortedBy { it.name.lowercase() }
    }
    var selected by remember { mutableStateOf<String?>(null) }
    var addMode by remember { mutableStateOf(false) }
    var initialCustomer by remember { mutableStateOf("") }
    var initialType by remember { mutableStateOf("GIVEN") }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("SEMUA") }

    BackHandler(enabled = addMode || selected != null) {
        when {
            addMode -> addMode = false
            selected != null -> selected = null
        }
    }

    when {
        addMode -> AddDebtScreen(customers.map { it.name }, initialCustomer, initialType, onBack = { addMode = false },
            onSave = { name, phone, type, amount, note, due ->
                vm.add(name, phone, type, amount, note, due); addMode = false; initialCustomer = ""
            })
        selected != null -> {
            val customer = customers.firstOrNull { it.name == selected }
            if (customer == null) selected = null
            else CustomerDetailScreen(customer, onBack = { selected = null }, onAdd = { type ->
                initialCustomer = customer.name
                initialType = type
                addMode = true
            })
        }
        else -> HomeScreen(customers, search, { search = it }, filter, { filter = it },
            onSelect = { selected = it }, onAdd = { initialCustomer = ""; initialType = "GIVEN"; addMode = true })
    }
}

@Composable
private fun AppHeader(title: String, onBack: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF063B83)).height(82.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) Text("‹", color = Color.White, fontSize = 38.sp, modifier = Modifier.clickable { onBack() }.padding(end = 10.dp))
        Surface(shape = CircleShape, color = Color(0xFFFFB800), modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.ShoppingCart, null, tint = Color(0xFF073B80), modifier = Modifier.size(30.dp)) }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            if (onBack == null) Text("CATAT • KELOLA • PANTAU", color = Color(0xFFB9D8FF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        if (onBack == null) {
            Icon(Icons.Filled.Notifications, null, tint = Color.White, modifier = Modifier.size(25.dp))
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Filled.Settings, null, tint = Color.White, modifier = Modifier.size(25.dp))
        } else trailing?.invoke()
    }
}

@Composable
private fun HomeScreen(customers: List<CustomerSummary>, search: String, onSearch: (String) -> Unit,
                       filter: String, onFilter: (String) -> Unit, onSelect: (String) -> Unit, onAdd: () -> Unit) {
    val receivable = customers.sumOf { it.balance.coerceAtLeast(0) }
    val payable = customers.sumOf { (-it.balance).coerceAtLeast(0) }
    Scaffold(topBar = { AppHeader("BIMFAT STORE") }, floatingActionButton = {
        ExtendedFloatingActionButton(onClick = onAdd, containerColor = Color(0xFF064DEB), contentColor = Color.White,
            shape = RoundedCornerShape(20.dp), elevation = FloatingActionButtonDefaults.elevation(8.dp)) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("CATAT UTANG", fontWeight = FontWeight.ExtraBold)
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).background(Color(0xFFF7F9FC))) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(3.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SummaryCell("UTANG SAYA", rupiah.format(payable), Color(0xFF00A94F), Icons.Filled.AccountBalanceWallet, Modifier.weight(1f))
                        SummaryCell("UTANG PELANGGAN", rupiah.format(receivable), Color(0xFFE50920), Icons.Filled.Groups, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(Modifier.fillMaxWidth().height(54.dp).clickable { }, shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFF2F7FF), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFB9D2F4))) {
                        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.BarChart, null, tint = Color(0xFF0754B8), modifier = Modifier.size(27.dp))
                            Text("Lihat Laporan Utang", Modifier.weight(1f).padding(start = 12.dp), color = Color(0xFF082E70), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Icon(Icons.Filled.ChevronRight, null, tint = Color(0xFF082E70))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.weight(1f),
                    placeholder = { Text("Cari pelanggan") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true, shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFEAF2FF), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFD0E0F5))) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SwapVert, null, tint = Color(0xFF073B80))
                        Text("Urutkan", color = Color(0xFF073B80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf(Triple("SEMUA", Icons.Filled.FormatListBulleted, Color(0xFF0759E8)),
                    Triple("JATUH TEMPO", Icons.Filled.CalendarMonth, Color(0xFFE99A00)),
                    Triple("TERLAMBAT", Icons.Filled.ErrorOutline, Color(0xFFD92332))).forEach { (item, icon, tone) ->
                    val active = filter == item
                    Surface(Modifier.weight(1f).height(54.dp).clickable { onFilter(item) }, shape = RoundedCornerShape(16.dp),
                        color = if (active) tone else tone.copy(alpha = 0.10f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, tone.copy(alpha = if (active) 0f else 0.28f)),
                        shadowElevation = if (active) 5.dp else 0.dp) {
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, tint = if (active) Color.White else tone, modifier = Modifier.size(20.dp))
                            Text(item, modifier = Modifier.padding(start = 5.dp), color = if (active) Color.White else tone,
                                fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 90.dp)) {
                val visible = customers.filter { it.name.contains(search, true) }.filter {
                    when (filter) {
                        "JATUH TEMPO" -> it.rows.any { tx -> tx.dueAt > 0 && tx.dueAt <= System.currentTimeMillis() + 86_400_000L } && it.balance > 0
                        "TERLAMBAT" -> it.rows.any { tx -> tx.dueAt > 0 && tx.dueAt < System.currentTimeMillis() } && it.balance > 0
                        else -> true
                    }
                }
                items(visible, key = { it.name }) { customer ->
                    Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onSelect(customer.name) },
                        shape = RoundedCornerShape(18.dp), color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE9EDF3)), shadowElevation = 1.dp) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val palette = listOf(Color(0xFF1685E8), Color(0xFF7B35D5), Color(0xFF0C9B80), Color(0xFFE08A18))
                            val avatar = palette[kotlin.math.abs(customer.name.hashCode() % palette.size)]
                            Box(Modifier.size(52.dp).background(avatar, CircleShape), contentAlignment = Alignment.Center) {
                                Text(customer.name.take(1).uppercase(), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Text(customer.name, Modifier.weight(1f).padding(start = 14.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Column(horizontalAlignment = Alignment.End) {
                                Text(rupiah.format(kotlin.math.abs(customer.balance)), color = if (customer.balance > 0) Color(0xFFD51E2B) else Color(0xFF078F79), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                Text(when { customer.balance > 0 -> "Utang Pelanggan"; customer.balance < 0 -> "Utang Saya"; else -> "Lunas" }, color = Color(0xFF6C737D), fontSize = 11.sp)
                            }
                            Icon(Icons.Filled.ChevronRight, null, tint = Color(0xFF7B8490), modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCell(label: String, value: String, color: Color,
                        symbol: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Surface(modifier = modifier.height(122.dp), shape = RoundedCornerShape(23.dp), color = color, shadowElevation = 4.dp) {
        Column(Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.18f), modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(symbol, null, tint = Color.White, modifier = Modifier.size(27.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(label, color = Color.White, fontSize = 10.sp, lineHeight = 12.sp,
                fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2)
            Spacer(Modifier.height(5.dp))
            Text(value, color = Color.White, fontSize = 18.sp, lineHeight = 21.sp,
                fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1,
                softWrap = false)
        }
    }
}

@Composable
private fun CustomerDetailScreen(customer: CustomerSummary, onBack: () -> Unit, onAdd: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val totalDebt = customer.balance.coerceAtLeast(0)
    val phoneDigits = customer.phone.filter { it.isDigit() }
    Column(Modifier.fillMaxSize().background(Color(0xFFF0F5FF))) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF073B83)).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, null, tint = Color.White) }
            Surface(shape = CircleShape, color = Gold, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.ShoppingCart, null, tint = Color(0xFF073B83), modifier = Modifier.size(29.dp)) }
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(customer.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(customer.phone.ifBlank { "Nomor telepon belum tersedia" }, color = Color(0xFFDCEBFF), fontSize = 12.sp, maxLines = 1)
            }
            IconButton(onClick = {
                if (customer.phone.isNotBlank()) context.startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:${customer.phone}")))
            }) { Icon(Icons.Filled.Call, null, tint = Color.White) }
            IconButton(onClick = {
                if (phoneDigits.isNotBlank()) {
                    val number = if (phoneDigits.startsWith("0")) "62" + phoneDigits.drop(1) else phoneDigits
                    context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$number")))
                }
            }) { Icon(Icons.Filled.Chat, null, tint = Color(0xFF35D46A)) }
            IconButton(onClick = { }) { Icon(Icons.Filled.MoreVert, null, tint = Color.White) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp).padding(top = 12.dp)) {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(4.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val avatarColors = listOf(Color(0xFF1685E8), Color(0xFF7B35D5), Color(0xFF0C9B80), Color(0xFFE08A18))
                        val avatar = avatarColors[kotlin.math.abs(customer.name.hashCode() % avatarColors.size)]
                        Box(Modifier.size(64.dp).background(avatar, CircleShape), contentAlignment = Alignment.Center) {
                            Text(customer.name.take(1).uppercase(), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(customer.name, color = Color(0xFF111827), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            Text(customer.phone.ifBlank { "Pelanggan BIMFAT STORE" }, color = Color(0xFF64748B), fontSize = 12.sp)
                        }
                        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFE7F0FF)) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Groups, null, tint = Color(0xFF0754B8), modifier = Modifier.size(18.dp))
                                Text(" Pelanggan", color = Color(0xFF0754B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                        color = Color(0xFFE50920), shadowElevation = 3.dp) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.18f), modifier = Modifier.size(56.dp)) {
                                Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Payments, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("Total Utang ${customer.name}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(rupiah.format(totalDebt), color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                            Button(onClick = { onAdd("RECEIVED") },
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color(0xFF18212B)),
                                shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp)) {
                                Icon(Icons.Filled.CheckCircle, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Lunaskan", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(Modifier.fillMaxWidth().clickable { }, shape = RoundedCornerShape(16.dp), color = Color(0xFFE5F0FF)) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CalendarMonth, null, tint = Color(0xFF0860D7), modifier = Modifier.size(25.dp))
                            Text("Atur Tanggal Jatuh Tempo", Modifier.weight(1f).padding(start = 10.dp),
                                color = Color(0xFF102D70), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Icon(Icons.Filled.ChevronRight, null, tint = Color(0xFF102D70))
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val shortcuts = listOf(
                    Triple("Laporan", Icons.Filled.BarChart, Color(0xFFE8F1FF)),
                    Triple("Tagih Utang", Icons.Filled.LocalAtm, Color(0xFFF0E9FF)),
                    Triple("Ingatkan", Icons.Filled.NotificationsActive, Color(0xFFFFF3DA)),
                    Triple("Ingatkan via", Icons.Filled.Send, Color(0xFFE1F7EE))
                )
                shortcuts.forEach { (label, icon, bg) ->
                    Surface(Modifier.weight(1f).height(82.dp), shape = RoundedCornerShape(16.dp), color = bg,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E7F0))) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(icon, null, tint = when(label) {
                                "Laporan" -> Color(0xFF0873E8); "Tagih Utang" -> Color(0xFF8039D8)
                                "Ingatkan" -> Color(0xFFE99A00); else -> Color(0xFF00A96B)
                            }, modifier = Modifier.size(27.dp))
                            Spacer(Modifier.height(5.dp))
                            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF172554), textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().background(Color(0xFFDCEAFF), RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).padding(horizontal = 12.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CalendarMonth, null, tint = Color(0xFF174A91), modifier = Modifier.size(19.dp))
                Text("Tanggal", Modifier.weight(1f).padding(start = 7.dp), color = Color(0xFF174A91), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Icon(Icons.Filled.ArrowDownward, null, tint = Color(0xFF0AAB60), modifier = Modifier.size(16.dp))
                Text(" Terima", Modifier.weight(1f), color = Color(0xFF0A9B57), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Icon(Icons.Filled.ArrowUpward, null, tint = Color(0xFFE51D32), modifier = Modifier.size(16.dp))
                Text(" Berikan", color = Color(0xFFE51D32), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
                items(customer.rows, key = { it.id }) { tx ->
                    Surface(Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp),
                        color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E7F0)),
                        shadowElevation = 1.dp) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CalendarMonth, null, tint = Color(0xFF31558A), modifier = Modifier.size(20.dp))
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(Date(tx.createdAt)),
                                    color = Color(0xFF303746), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(if (tx.type == "RECEIVED") "Pembayaran diterima" else "Utang diberikan", color = Color(0xFF7A8494), fontSize = 11.sp)
                            }
                            Text(if (tx.type == "RECEIVED") rupiah.format(tx.amount) else "-",
                                Modifier.weight(0.7f), textAlign = TextAlign.Center, color = Color(0xFF0A9B57), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(if (tx.type == "GIVEN") rupiah.format(tx.amount) else "-",
                                Modifier.weight(0.8f), textAlign = TextAlign.End, color = Color(0xFFE51D32), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onAdd("GIVEN") }, Modifier.weight(1f).height(58.dp),
                shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE91D36)),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 5.dp)) {
                Icon(Icons.Filled.ArrowCircleUp, null); Spacer(Modifier.width(7.dp)); Text("Berikan", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
            Button(onClick = { onAdd("RECEIVED") }, Modifier.weight(1f).height(58.dp),
                shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00B968)),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 5.dp)) {
                Icon(Icons.Filled.ArrowCircleDown, null); Spacer(Modifier.width(7.dp)); Text("Terima", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun AddDebtScreen(
    customerNames: List<String>,
    initialCustomer: String,
    initialType: String,
    onBack: () -> Unit,
    onSave: (String, String, String, Long, String, Long) -> Unit
) {
    var type by remember { mutableStateOf(initialType) }
    var customer by remember { mutableStateOf(initialCustomer) }
    var phone by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dueDays by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val keypadView = LocalView.current
    fun keyFeedback() {
        keypadView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        keypadView.playSoundEffect(SoundEffectConstants.CLICK)
    }
    val contactPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    customer = cursor.getString(0).orEmpty()
                    phone = cursor.getString(1).orEmpty()
                }
            }
        }
    }
    val formattedAmount = remember(amount) {
        amount.toLongOrNull()?.let { NumberFormat.getNumberInstance(Locale("id", "ID")).format(it) } ?: "0"
    }
    fun appendDigit(value: String) { amount = (amount + value).trimStart('0').take(15) }

    Column(Modifier.fillMaxSize().background(Color(0xFFF4F7FF))) {
        AppHeader("Catat Utang", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { type = "GIVEN" }, modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(28.dp), elevation = ButtonDefaults.buttonElevation(defaultElevation = if (type == "GIVEN") 5.dp else 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (type == "GIVEN") Color(0xFFE50928) else Color(0xFFE6EDFA),
                        contentColor = if (type == "GIVEN") Color.White else Color(0xFF374151))) {
                    Icon(Icons.Filled.ArrowCircleUp, null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(7.dp)); Text("Berikan", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
                Button(onClick = { type = "RECEIVED" }, modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(28.dp), elevation = ButtonDefaults.buttonElevation(defaultElevation = if (type == "RECEIVED") 5.dp else 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (type == "RECEIVED") Color(0xFF0872E8) else Color(0xFFE6EDFA),
                        contentColor = if (type == "RECEIVED") Color.White else Color(0xFF374151))) {
                    Icon(Icons.Filled.ArrowCircleDown, null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(7.dp)); Text("Terima", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 5.dp, bottom = 8.dp)) {
                Icon(Icons.Filled.Groups, null, tint = Color(0xFF0872E8), modifier = Modifier.size(25.dp))
                Text(if (type == "GIVEN") "Memberikan ke" else "Menerima dari",
                    Modifier.padding(start = 9.dp), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF101B3B))
            }
            Surface(Modifier.fillMaxWidth().height(54.dp).clickable {
                contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
            }, shape = RoundedCornerShape(17.dp), color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFC7D5EE))) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ContactPhone, null, tint = Color(0xFF0872E8), modifier = Modifier.size(25.dp))
                    Text(if (customer.isBlank()) "Pilih nama dari kontak HP" else customer,
                        Modifier.weight(1f).padding(horizontal = 10.dp), color = if (customer.isBlank()) Color(0xFF4B5563) else Color(0xFF1F2937),
                        fontSize = 14.sp, maxLines = 1)
                    Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFE5F0FF)) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Groups, null, tint = Color(0xFF0754B8), modifier = Modifier.size(18.dp))
                            Text(" PILIH", color = Color(0xFF0754B8), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
            OutlinedTextField(value = customer, onValueChange = { customer = it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                placeholder = { Text("Atau ketik nama pelanggan") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true, shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF4385E8), unfocusedBorderColor = Color(0xFF9AA7BC), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White))
            OutlinedTextField(value = phone, onValueChange = { phone = it }, modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                placeholder = { Text("Nomor HP (opsional)") }, leadingIcon = { Icon(Icons.Filled.Call, null) },
                singleLine = true, shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF4385E8), unfocusedBorderColor = Color(0xFF9AA7BC), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White))
            Surface(Modifier.fillMaxWidth().padding(top = 10.dp).height(76.dp), shape = RoundedCornerShape(18.dp),
                color = if (type == "GIVEN") Color(0xFFFFE8ED) else Color(0xFFE5F1FF),
                border = androidx.compose.foundation.BorderStroke(1.dp, if (type == "GIVEN") Color(0xFFFFB7C5) else Color(0xFFBBD5FF))) {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Payments, null, tint = if (type == "GIVEN") Color(0xFFE50928) else Color(0xFF0872E8), modifier = Modifier.size(32.dp))
                    Text(if (type == "GIVEN") "Memberikan sejumlah" else "Menerima sejumlah",
                        Modifier.weight(1f).padding(start = 10.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF101B3B))
                    Text("Rp $formattedAmount", color = if (type == "GIVEN") Color(0xFFD60928) else Color(0xFF0754B8),
                        fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
            OutlinedTextField(value = note, onValueChange = { note = it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                placeholder = { Text("Catatan (opsional)") }, leadingIcon = { Icon(Icons.Filled.EditNote, null) },
                singleLine = true, shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF4385E8), unfocusedBorderColor = Color(0xFF9AA7BC), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White))
            OutlinedTextField(value = dueDays, onValueChange = { dueDays = it.filter(Char::isDigit).take(3) },
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp), placeholder = { Text("Jatuh tempo dalam hari (opsional)") },
                leadingIcon = { Icon(Icons.Filled.CalendarMonth, null) }, trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { dueDays = ((dueDays.toIntOrNull() ?: 0) - 1).coerceAtLeast(0).toString() }) { Icon(Icons.Filled.Remove, null, tint = Color(0xFF0872E8)) }
                        Text(dueDays.ifBlank { "0" }, fontWeight = FontWeight.Bold, color = Color(0xFF101B3B))
                        IconButton(onClick = { dueDays = ((dueDays.toIntOrNull() ?: 0) + 1).coerceAtMost(999).toString() }) { Icon(Icons.Filled.Add, null, tint = Color(0xFF0872E8)) }
                    }
                }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF4385E8), unfocusedBorderColor = Color(0xFF9AA7BC), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White))
        }

        val keyRows = listOf(listOf("C", "÷", "×", "⌫"), listOf("1", "2", "3", "−"),
            listOf("4", "5", "6", "+"), listOf("7", "8", "9", ""))
        Column(Modifier.fillMaxWidth().background(Color(0xFFEAF1FF)).padding(horizontal = 9.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            keyRows.forEach { keys ->
                Row(Modifier.fillMaxWidth().height(49.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    keys.forEach { key ->
                        if (key.isBlank()) Spacer(Modifier.weight(1f).fillMaxHeight()) else {
                            val utility = key in listOf("C", "⌫", "÷", "×", "−", "+")
                            Surface(Modifier.weight(1f).fillMaxHeight().clickable {
                                keyFeedback()
                                when (key) {
                                    "C" -> amount = ""
                                    "⌫" -> amount = amount.dropLast(1)
                                    in listOf("0","1","2","3","4","5","6","7","8","9") -> appendDigit(key)
                                    else -> Unit
                                }
                            }, shape = RoundedCornerShape(15.dp), color = if (utility) Color(0xFFDCE9FF) else Color.White,
                                shadowElevation = 2.dp, border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFD1DFFF))) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(key, fontSize = if (key == "⌫") 25.sp else 22.sp, fontWeight = FontWeight.ExtraBold,
                                        color = if (utility) Color(0xFF073B83) else Color(0xFF27334D))
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(55.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("0", "000", ",").forEach { key ->
                    Surface(Modifier.weight(1f).fillMaxHeight().clickable {
                        keyFeedback()
                        when (key) { "0" -> appendDigit("0"); "000" -> appendDigit("000"); else -> Unit }
                    }, shape = RoundedCornerShape(15.dp), color = Color.White, shadowElevation = 2.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFD1DFFF))) {
                        Box(contentAlignment = Alignment.Center) { Text(key, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF172554)) }
                    }
                }
                Surface(Modifier.weight(1f).fillMaxHeight().clickable {
                    keyFeedback()
                    val days = dueDays.toLongOrNull() ?: 0L
                    val due = if (days > 0) System.currentTimeMillis() + days * 86_400_000L else 0L
                    onSave(customer, phone, type, amount.toLongOrNull() ?: 0L, note, due)
                }, shape = RoundedCornerShape(17.dp), color = Color(0xFF0754E8), shadowElevation = 5.dp) {
                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Save, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(6.dp)); Text("SIMPAN", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}