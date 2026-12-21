package com.bimfat.store

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bimfat.store.data.AppDatabase
import com.bimfat.store.data.TransactionEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).transactionDao()
        setContent {
            val vm: StoreViewModel = viewModel(factory = StoreViewModel.Factory(dao))
            MaterialTheme { StoreScreen(vm) }
        }
    }
}

class StoreViewModel(private val dao: com.bimfat.store.data.TransactionDao) : ViewModel() {
    val transactions = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun add(name: String, type: String, amount: Long, note: String) {
        if (name.isBlank() || amount <= 0) return
        viewModelScope.launch {
            dao.insert(TransactionEntity(UUID.randomUUID().toString(), name.trim(), type, amount, note.trim(), System.currentTimeMillis()))
        }
    }
    class Factory(private val dao: com.bimfat.store.data.TransactionDao) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = StoreViewModel(dao) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreScreen(vm: StoreViewModel) {
    val rows by vm.transactions.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var customer by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("GIVEN") }
    val rupiah = remember { NumberFormat.getCurrencyInstance(Locale("id", "ID")) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("BIMFAT STORE") }) },
        floatingActionButton = { FloatingActionButton(onClick = { showAdd = true }) { Text("+") } }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("Ringkasan transaksi", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Jumlah transaksi tersimpan")
                    Text(rows.size.toString(), style = MaterialTheme.typography.headlineMedium)
                    Text("Data disimpan lokal di perangkat dan tidak dihapus saat aplikasi ditutup atau logout.")
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Riwayat", style = MaterialTheme.typography.titleLarge)
            if (rows.isEmpty()) {
                Text("Belum ada transaksi. Tekan + untuk mencatat utang atau pembayaran.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows, key = { it.id }) { item ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(item.customerName, style = MaterialTheme.typography.titleMedium)
                                Text(if (item.type == "GIVEN") "Uang diberikan / pelanggan berutang" else "Uang diterima / pembayaran")
                                Text(rupiah.format(item.amount))
                                if (item.note.isNotBlank()) Text(item.note)
                                Text(java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(java.util.Date(item.createdAt)), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Tambah transaksi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(customer, { customer = it }, label = { Text("Nama pelanggan") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "GIVEN", onClick = { type = "GIVEN" }, label = { Text("Uang diberikan") })
                        FilterChip(selected = type == "RECEIVED", onClick = { type = "RECEIVED" }, label = { Text("Uang diterima") })
                    }
                    OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("Nominal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(note, { note = it }, label = { Text("Catatan") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.add(customer, type, amount.toLongOrNull() ?: 0L, note)
                    customer = ""; amount = ""; note = ""; showAdd = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Batal") } }
        )
    }
}
