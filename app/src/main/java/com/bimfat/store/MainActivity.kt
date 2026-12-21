package com.bimfat.store

import android.os.Bundle
import android.content.Intent
import android.provider.ContactsContract
import android.view.HapticFeedbackConstants
import android.view.SoundEffectConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
    Scaffold(topBar = { AppHeader("BIMFAT STORE", trailing = { Text("↻", color = Color.White, fontSize = 25.sp) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                containerColor = Gold,
                contentColor = Color.Black
            ) {
                Text("＋  CATAT UTANG", fontWeight = FontWeight.Bold)
            }
        }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).background(Color(0xFFF7F9FC))) {
            Card(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp), elevation = CardDefaults.cardElevation(2.dp)) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SummaryCell("UTANG SAYA", rupiah.format(payable), Color(0xFF078F79), "▣", Modifier.weight(1f))
                        SummaryCell("UTANG PELANGGAN", rupiah.format(receivable), Color(0xFFD92D3A), "♙", Modifier.weight(1f))
                    }
                    HorizontalDivider()
                    Text("▥   Lihat Laporan Utang     ›", Modifier.fillMaxWidth().clickable { }.padding(18.dp), fontSize = 17.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(search, onSearch, Modifier.weight(1f), placeholder = { Text("Cari pelanggan") }, singleLine = true)
                Text("  ↓ Urutkan", fontSize = 13.sp)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf(Triple("SEMUA", "☷", Color(0xFF1769E0)), Triple("JATUH TEMPO", "▦", Color(0xFFF0A000)), Triple("TERLAMBAT", "!", Color(0xFFD92D3A))).forEach { (item, symbol, tone) ->
                    val active = filter == item
                    Surface(modifier = Modifier.weight(1f).height(46.dp).clickable { onFilter(item) },
                        shape = RoundedCornerShape(12.dp), color = if (active) tone else tone.copy(alpha = 0.11f),
                        shadowElevation = if (active) 4.dp else 0.dp) {
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Text(symbol, color = if (active) Color.White else tone, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            Text(item, modifier = Modifier.padding(start = 3.dp), color = if (active) Color.White else tone,
                                fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                val visible = customers.filter { it.name.contains(search, true) }.filter {
                    when (filter) {
                        "JATUH TEMPO" -> it.rows.any { tx -> tx.dueAt > 0 && tx.dueAt <= System.currentTimeMillis() + 86_400_000L } && it.balance > 0
                        "TERLAMBAT" -> it.rows.any { tx -> tx.dueAt > 0 && tx.dueAt < System.currentTimeMillis() } && it.balance > 0
                        else -> true
                    }
                }
                items(visible, key = { it.name }) { customer ->
                    Row(Modifier.fillMaxWidth().clickable { onSelect(customer.name) }.padding(horizontal = 22.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(54.dp).background(Color(0xFFDCE8EF), CircleShape), contentAlignment = Alignment.Center) {
                            Text(customer.name.take(1).uppercase(), color = Blue, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(customer.name, Modifier.weight(1f).padding(start = 16.dp), fontSize = 18.sp)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(rupiah.format(kotlin.math.abs(customer.balance)), color = if (customer.balance > 0) Red else Green,
                                fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(when { customer.balance > 0 -> "Utang Pelanggan"; customer.balance < 0 -> "Utang Saya"; else -> "Lunas" },
                                color = Color.Gray, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = Color(0xFFE7E7E7))
                }
            }
        }
    }
}

@Composable
private fun SummaryCell(label: String, value: String, color: Color, symbol: String, modifier: Modifier) {
    Surface(
        modifier = modifier.heightIn(min = 112.dp),
        shape = RoundedCornerShape(18.dp),
        color = color,
        shadowElevation = 5.dp
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 17.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.19f), modifier = Modifier.size(38.dp)) {
                Box(contentAlignment = Alignment.Center) { Text(symbol, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                label,
                color = Color.White.copy(alpha = 0.96f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(11.dp))
            Text(
                value,
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CustomerDetailScreen(customer: CustomerSummary, onBack: () -> Unit, onAdd: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xFFF4F6F8))) {
        AppHeader(customer.name, onBack, trailing = { Text(customer.phone, color = Color.White, fontSize = 12.sp) })
        Card(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Total Utang ${customer.name}")
                        Text(rupiah.format(customer.balance.coerceAtLeast(0)), color = Red, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(onClick = { onAdd("RECEIVED") }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)) {
                        Text("Lunaskan")
                    }
                }
                HorizontalDivider()
                Text("▦   Atur Tanggal Jatuh Tempo      ›", Modifier.clickable { }.padding(18.dp), fontWeight = FontWeight.SemiBold)
            }
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(18.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Laporan", "Tagih Utang", "Ingatkan", "Ingatkan via").forEach {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(when(it) { "Laporan" -> "⇩"; "Tagih Utang" -> "Rp"; "Ingatkan" -> "◉"; else -> "➦" }, fontSize = 22.sp)
                        Text(it, fontSize = 12.sp)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp).background(Color(0xFFEFF2FA)).padding(12.dp)) {
            Text("Tanggal", Modifier.weight(1f), color = Color.DarkGray)
            Text("Terima", Modifier.weight(1f), textAlign = TextAlign.Center, color = Green)
            Text("Berikan", Modifier.weight(1f), textAlign = TextAlign.End, color = Red)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(customer.rows, key = { it.id }) { tx ->
                Row(Modifier.fillMaxWidth().background(Color.White).padding(vertical = 22.dp, horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(Date(tx.createdAt)), Modifier.weight(1f), color = Color.Gray)
                    Text(if (tx.type == "RECEIVED") rupiah.format(tx.amount) else "-", Modifier.weight(1f),
                        textAlign = TextAlign.Center, color = Green, fontWeight = FontWeight.Bold)
                    Text(if (tx.type == "GIVEN") rupiah.format(tx.amount) else "-", Modifier.weight(1f),
                        textAlign = TextAlign.End, color = Red, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider()
            }
        }
        Row(Modifier.fillMaxWidth().background(Color.White).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onAdd("GIVEN") }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Berikan") }
            Button(onClick = { onAdd("RECEIVED") }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("Terima") }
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
    var showCustomerSuggestions by remember { mutableStateOf(false) }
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
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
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
    fun appendDigit(value: String) {
        amount = (amount + value).trimStart('0').take(15)
        if (amount.isEmpty()) amount = ""
    }

    Column(Modifier.fillMaxSize().background(Color.White)) {
        AppHeader("Catat Utang", onBack)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = { type = "GIVEN" },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (type == "GIVEN") Red else Color(0xFFE5E7EB),
                    contentColor = if (type == "GIVEN") Color.White else Color.DarkGray)
            ) { Text("◉  Berikan", fontWeight = FontWeight.Bold) }
            Button(
                onClick = { type = "RECEIVED" },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (type == "RECEIVED") Green else Color(0xFFE5E7EB),
                    contentColor = if (type == "RECEIVED") Color.White else Color.DarkGray)
            ) { Text("◯  Terima", fontWeight = FontWeight.Bold) }
        }

        Text(if (type == "GIVEN") "Memberikan ke" else "Menerima dari",
            Modifier.padding(start = 18.dp, bottom = 6.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(56.dp)
                .background(Color.White, RoundedCornerShape(10.dp))
                .clickable {
                    contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("♙", Modifier.padding(start = 14.dp), color = Color.Gray, fontSize = 23.sp)
            Text(if (customer.isBlank()) "Pilih nama dari kontak HP" else customer,
                Modifier.weight(1f).padding(horizontal = 12.dp),
                color = if (customer.isBlank()) Color.Gray else Color.DarkGray, fontSize = 16.sp)
            Text("PILIH", Modifier.padding(horizontal = 14.dp), color = Blue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        OutlinedTextField(
            value = customer,
            onValueChange = { customer = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp),
            placeholder = { Text("Atau ketik nama pelanggan") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp)
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            placeholder = { Text("Nomor HP (opsional)") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp)
        )

        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0xFFEFF7FC)).padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (type == "GIVEN") "Memberikan sejumlah" else "Menerima sejumlah",
                Modifier.weight(1f), fontSize = 16.sp)
            Text("Rp $formattedAmount", color = Red, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }

        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            placeholder = { Text("Catatan (opsional)") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp)
        )
        OutlinedTextField(
            value = dueDays,
            onValueChange = { dueDays = it.filter(Char::isDigit).take(3) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            placeholder = { Text("Jatuh tempo dalam hari (opsional)") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp)
        )

        Spacer(Modifier.weight(1f))

        val keyRows = listOf(
            listOf("C", "÷", "×", "⌫"),
            listOf("1", "2", "3", "−"),
            listOf("4", "5", "6", "+"),
            listOf("7", "8", "9", "")
        )
        Column(
            Modifier.fillMaxWidth()
                .background(Color(0xFFF3F5F7))
                .padding(horizontal = 7.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            keyRows.forEach { keys ->
                Row(Modifier.fillMaxWidth().height(54.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    keys.forEach { key ->
                        if (key.isBlank()) {
                            Spacer(Modifier.weight(1f).fillMaxHeight())
                        } else {
                            val isUtility = key in listOf("C", "⌫", "÷", "×", "−", "+")
                            Surface(
                                modifier = Modifier.weight(1f).fillMaxHeight().clickable {
                                    keyFeedback()
                                    when (key) {
                                        "C" -> amount = ""
                                        "⌫" -> amount = amount.dropLast(1)
                                        in listOf("0","1","2","3","4","5","6","7","8","9") -> appendDigit(key)
                                        else -> Unit
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isUtility) Color(0xFFE8EDF1) else Color.White,
                                shadowElevation = 1.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(key, fontSize = if (key == "⌫") 24.sp else 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (key == "C" || key == "⌫") Blue else Color(0xFF46515B))
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(58.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("0", "000", ",").forEach { key ->
                    Surface(
                        modifier = Modifier.weight(1f).fillMaxHeight().clickable {
                            keyFeedback()
                            when (key) {
                                "0" -> appendDigit("0")
                                "000" -> appendDigit("000")
                                "," -> Unit
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        shadowElevation = 1.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(key, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color(0xFF46515B))
                        }
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f).fillMaxHeight().clickable {
                        keyFeedback()
                        val days = dueDays.toLongOrNull() ?: 0L
                        val due = if (days > 0) System.currentTimeMillis() + days * 86_400_000L else 0L
                        onSave(customer, phone, type, amount.toLongOrNull() ?: 0L, note, due)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = Gold,
                    shadowElevation = 3.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("SIMPAN", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF17212B))
                    }
                }
            }
        }
    }
}
